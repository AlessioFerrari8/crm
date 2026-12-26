// Scans templates and TypeScript sources for user-facing text that bypasses the dictionaries.
// Run from frontend/:  node scripts/check-i18n.mjs
import { parseTemplate } from '@angular/compiler';
import { readFileSync, readdirSync } from 'node:fs';
import { join, relative } from 'node:path';
import ts from 'typescript';

const root = join(import.meta.dirname, '..', 'src', 'app');

// brands, formats, units and code samples that read the same in every language
const ALLOWED = new Set([
  'CRM', 'Email', 'CSV', 'PDF', 'URL', 'API', 'IMAP', 'SMTP', 'SSL', 'XML',
  'Webhook', 'Webhooks', 'Webhook URL', 'ical', 'iCal', 'MFA', 'NPS', 'SDI', 'IT', 'EN', 'KPI', 'EUR', 'Ctrl', 'Ctrl K', 'Esc', 'px', 'KB', 'MB', 'Cal.com', 'Thymeleaf',
  'create_nps_response', 'company.logo', 'imap.gmail.com', 'dd/MM/yyyy', 'dd-MM-yyyy', 'yyyy-MM-dd', 'MM/dd/yyyy',
  // code samples of the PDF template editor (the outer punctuation is trimmed before the lookup)
  'doc.number', 'company.vatNumber', 'totals.total',
]);
const TEXT_ATTRS = new Set(['title', 'placeholder', 'aria-label', 'alt', 'label', 'aria-description']);
const ITALIAN = /[àèéìòù]|\b(il|lo|la|le|gli|un|uno|una|di|del|della|dei|delle|per|con|non|che|nel|nella|sono|nessun|nessuna|salva|annulla|elimina|eliminare|modifica|aggiungi|nuovo|nuova|errore|seleziona|cerca|campo|valore|nome|totale|caricamento|impossibile|riuscito|fallito|creato|salvato|eliminato|aggiornato)\b/i;

const files = readdirSync(root, { recursive: true })
  .map((f) => join(root, f))
  .filter((f) => !f.includes(`${join('app', 'i18n')}`) && !f.endsWith('.spec.ts'));

const findings = [];
const report = (file, line, text) => findings.push(`${relative(root, file)}:${line}  ${text.trim()}`);
const isText = (s) => {
  const t = s.replace(/&\w+;/g, ' ').trim().replace(/^[^\p{L}]+|[^\p{L}]+$/gu, '');
  return /\p{L}{2,}/u.test(t) && !ALLOWED.has(t);
};

/** String literals that end up on screen inside a binding expression. */
function literalsIn(node, out) {
  if (!node || typeof node !== 'object') return;
  const name = node.constructor.name;
  // translation keys, pipe formats and comparison operands are not UI text
  if (name === 'Call' && /i18n|enumLabel/.test(node.receiver?.name ?? node.receiver?.receiver?.name ?? '')) return;
  if (name === 'Call' && ['t', 'enumLabel'].includes(node.receiver?.name)) return;
  if (name === 'BindingPipe') return literalsIn(node.exp, out);
  if (name === 'Binary' && /^[!=]==?$/.test(node.operation)) return;
  if (name === 'LiteralPrimitive') {
    if (typeof node.value === 'string') out.push(node.value);
    return;
  }
  if (name === 'KeyedRead') return literalsIn(node.receiver, out);
  if (name === 'Conditional') return void [node.trueExp, node.falseExp].forEach((n) => literalsIn(n, out));
  for (const [key, value] of Object.entries(node)) {
    if (key === 'span' || key === 'sourceSpan' || key === 'nameSpan') continue;
    if (Array.isArray(value)) value.forEach((v) => literalsIn(v, out));
    else if (value && typeof value === 'object') literalsIn(value, out);
  }
}

function scanTemplate(file) {
  const parsed = parseTemplate(readFileSync(file, 'utf8'), file, { preserveWhitespaces: false });
  if (parsed.errors?.length) report(file, 0, `template does not parse: ${parsed.errors[0].msg}`);
  const visit = (node) => {
    const line = (node.sourceSpan?.start.line ?? 0) + 1;
    const kind = node.constructor.name.replace(/\$\d+$/, '');
    if (kind === 'Text' && isText(node.value)) report(file, line, node.value);
    if (kind === 'BoundText') {
      const ast = node.value.ast ?? node.value;
      for (const s of ast.strings ?? []) if (isText(s)) report(file, line, s);
      const out = [];
      (ast.expressions ?? []).forEach((e) => literalsIn(e, out));
      out.filter(isText).forEach((s) => report(file, line, s));
    }
    for (const a of node.attributes ?? []) {
      if (a.constructor.name.startsWith('TextAttribute') && TEXT_ATTRS.has(a.name) && isText(a.value)) report(file, line, `${a.name}="${a.value}"`);
    }
    for (const input of node.inputs ?? []) {
      if (!TEXT_ATTRS.has(input.name)) continue;
      const out = [];
      literalsIn(input.value.ast ?? input.value, out);
      out.filter(isText).forEach((s) => report(file, line, `[${input.name}] ${s}`));
    }
    for (const key of ['children', 'branches', 'cases', 'groups', 'empty', 'placeholder', 'loading', 'error']) {
      const value = node[key];
      if (Array.isArray(value)) value.forEach(visit);
      else if (value && typeof value === 'object') visit(value);
    }
  };
  parsed.nodes.forEach(visit);
}

function scanSource(file) {
  const source = ts.createSourceFile(file, readFileSync(file, 'utf8'), ts.ScriptTarget.Latest, true);
  const line = (n) => source.getLineAndCharacterOfPosition(n.getStart()).line + 1;
  const visit = (node) => {
    // imports, and backend data keys such as p['attività']
    if (ts.isImportDeclaration(node) || (ts.isElementAccessExpression(node.parent ?? node) && node === node.parent.argumentExpression)) return;
    if (ts.isStringLiteralLike(node) || node.kind === ts.SyntaxKind.TemplateHead || node.kind === ts.SyntaxKind.TemplateMiddle || node.kind === ts.SyntaxKind.TemplateTail) {
      const call = ts.isCallExpression(node.parent) ? node.parent.expression.getText() : '';
      const prop = ts.isPropertyAssignment(node.parent) && node.parent.initializer === node ? node.parent.name.getText() : '';
      const shown = /(toasts?\.\w+|\.ask|^prompt|^alert|^confirm|[eE]rror\.set|message\.set)$/.test(call) || /^(label|title|placeholder|header)$/.test(prop);
      if (isText(node.text) && (ITALIAN.test(node.text) || shown) && !/^[\w-]+(\.[\w-]+)+$/.test(node.text)) report(file, line(node), JSON.stringify(node.text));
    }
    ts.forEachChild(node, visit);
  };
  visit(source);
}

for (const file of files) {
  if (file.endsWith('.html')) scanTemplate(file);
  else if (file.endsWith('.ts')) scanSource(file);
}
// inline templates
for (const file of files.filter((f) => f.endsWith('.ts'))) {
  const match = /template:\s*`([\s\S]*?)`/.exec(readFileSync(file, 'utf8'));
  if (!match) continue;
  const nodes = parseTemplate(match[1], file).nodes;
  const walk = (n) => {
    if (n.constructor.name.startsWith('Text') && isText(n.value ?? '')) report(file, 0, n.value);
    (n.children ?? n.branches ?? []).forEach(walk);
  };
  nodes.forEach(walk);
}

// the product name lives in core/brand.ts; these two static files cannot import it
const appName = /APP_NAME = '([^']+)'/.exec(readFileSync(join(root, 'core', 'brand.ts'), 'utf8'))[1];
const manifest = JSON.parse(readFileSync(join(root, '..', '..', 'public', 'manifest.webmanifest'), 'utf8'));
if (manifest.name !== appName || manifest.short_name !== appName) findings.push(`manifest.webmanifest: the name is not ${appName}`);
if (!readFileSync(join(root, '..', 'index.html'), 'utf8').includes(`<title>${appName}</title>`)) findings.push(`index.html: the title is not ${appName}`);

if (findings.length) {
  console.log(findings.join('\n'));
  console.log(`\n${findings.length} possible untranslated strings`);
  process.exit(1);
}
console.log('No untranslated strings found.');
