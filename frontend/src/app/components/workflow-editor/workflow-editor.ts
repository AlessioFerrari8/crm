import { Component, computed, ElementRef, inject, model, signal, viewChild } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { Clock, Filter, LucideAngularModule, Play, Repeat, Trash2, Zap } from 'lucide-angular';
import { catchError, of } from 'rxjs';

import { labelOf } from '../../core/label';
import { ObjectType } from '../../models/object-type';
import { WfGraph, WfNode, WfNodeType } from '../../models/workflow-graph';
import { I18nService, TranslationKey } from '../../services/i18n';
import { ObjectTypeService } from '../../services/object-type.service';

const NODE_W = 200;
const NODE_H = 64;

type SchedulePreset = 'daily' | 'weekly' | 'monthly' | 'custom';

interface ScheduleValues {
  preset: SchedulePreset;
  hour: number;
  minute: number;
  weekday: number;
  monthDay: number | 'L';
}

const DEFAULT_HOUR = 7;
const DEFAULT_MINUTE = 0;
const DEFAULT_WEEKDAY = 1;
const DEFAULT_MONTH_DAY = 1;

// l'orario dell'editor sono cinque campi (minuti ora giorno mese giorno-settimana)
function scheduleCron(preset: SchedulePreset, hour: number, minute: number, weekday: number, monthDay: number | 'L'): string {
  const time = `${minute} ${hour}`;
  if (preset === 'weekly') return `${time} * * ${weekday}`;
  if (preset === 'monthly') return `${time} ${monthDay} * *`;
  return `${time} * * *`;
}

function parseSchedule(raw: string): ScheduleValues {
  const fallback: ScheduleValues = {
    preset: 'custom', hour: DEFAULT_HOUR, minute: DEFAULT_MINUTE, weekday: DEFAULT_WEEKDAY, monthDay: DEFAULT_MONTH_DAY
  };
  const fields = raw.trim().split(/\s+/);
  if (fields.length !== 5) return fallback;
  const [minText, hourText, dom, month, dow] = fields;
  const minute = integerIn(minText, 0, 59);
  const hour = integerIn(hourText, 0, 23);
  if (minute === null || hour === null || month !== '*') return fallback;
  if (dom === '*' && dow === '*') return { preset: 'daily', hour, minute, weekday: DEFAULT_WEEKDAY, monthDay: DEFAULT_MONTH_DAY };
  if (dom === '*') {
    const weekday = integerIn(dow, 0, 7);
    if (weekday !== null) return { preset: 'weekly', hour, minute, weekday: weekday === 7 ? 0 : weekday, monthDay: DEFAULT_MONTH_DAY };
  }
  if (dow === '*') {
    if (dom === 'L') return { preset: 'monthly', hour, minute, weekday: DEFAULT_WEEKDAY, monthDay: 'L' };
    const monthDay = integerIn(dom, 1, 31);
    if (monthDay !== null) return { preset: 'monthly', hour, minute, weekday: DEFAULT_WEEKDAY, monthDay };
  }
  return fallback;
}

function integerIn(text: string, min: number, max: number): number | null {
  if (!/^\d+$/.test(text)) return null;
  const value = Number(text);
  return value >= min && value <= max ? value : null;
}

export const TRIGGER_LABEL_KEYS: Record<string, TranslationKey> = {
  'record.created': 'wf.trigger.recordCreated',
  'record.updated': 'wf.trigger.recordUpdated',
  'record.deleted': 'wf.trigger.recordDeleted',
  'field.changed': 'wf.trigger.fieldChanged',
  'schedule': 'wf.trigger.schedule'
};

interface PaletteItem {
  type: WfNodeType;
  labelKey: TranslationKey;
  icon: unknown;
  color: string;
}

// Editor visuale a grafo dei workflow (porting di WorkflowEditor.tsx). Si collega col modello a due
// vie [(value)]: ogni mutazione (aggiungi nodo, collega, sposta, configura) riscrive il grafo nel
// signal del parent. Le connessioni si fanno a click (handle sorgente -> blocco destinazione), lo
// spostamento dei nodi a trascinamento. Il formato prodotto è eseguito tale e quale dal backend.
@Component({
  selector: 'app-workflow-editor',
  standalone: true,
  imports: [LucideAngularModule],
  templateUrl: './workflow-editor.html'
})
export class WorkflowEditor {
  protected readonly i18n = inject(I18nService);
  protected readonly labelOf = labelOf;
  private readonly objectTypeService = inject(ObjectTypeService);
  readonly value = model.required<WfGraph>();

  protected readonly objectTypes = toSignal(
    this.objectTypeService.loadAll().pipe(catchError(() => of<ObjectType[]>([]))),
    { initialValue: [] as ObjectType[] }
  );

  private readonly canvas = viewChild.required<ElementRef<HTMLDivElement>>('canvas');

  protected readonly NODE_W = NODE_W;
  protected readonly NODE_H = NODE_H;
  protected readonly CANVAS_W = 920;
  protected readonly CANVAS_H = 640;

  protected readonly TrashIcon = Trash2;

  protected readonly palette: PaletteItem[] = [
    { type: 'action', labelKey: 'wf.node.action', icon: Zap, color: 'var(--chart-1)' },
    { type: 'condition', labelKey: 'wf.node.condition', icon: Filter, color: 'var(--color-warning)' },
    { type: 'loop', labelKey: 'wf.node.loop', icon: Repeat, color: 'var(--chart-5)' },
    { type: 'delay', labelKey: 'wf.node.delay', icon: Clock, color: 'var(--color-muted)' }
  ];

  protected readonly handles: Record<WfNodeType, string[]> = {
    trigger: ['out'],
    action: ['out'],
    condition: ['true', 'false'],
    loop: ['each', 'done'],
    delay: ['out']
  };

  protected readonly actionTypes = [
    'update_record', 'create_record', 'create_link', 'create_task', 'create_reminder',
    'create_calendar_event', 'notify_user', 'send_email', 'send_webhook', 'call_api', 'delay'
  ];

  protected readonly triggerEvents: { value: string; labelKey: TranslationKey }[] =
    Object.entries(TRIGGER_LABEL_KEYS).map(([value, labelKey]) => ({ value, labelKey }));

  protected readonly conditionOps = ['eq', 'neq', 'gt', 'lt', 'contains', 'is_set', 'in_days'];

  protected readonly schedulePresets: { value: SchedulePreset; labelKey: TranslationKey }[] = [
    { value: 'daily', labelKey: 'wf.schedule.daily' },
    { value: 'weekly', labelKey: 'wf.schedule.weekly' },
    { value: 'monthly', labelKey: 'wf.schedule.monthly' },
    { value: 'custom', labelKey: 'wf.schedule.custom' }
  ];

  protected readonly weekdays: { value: number; labelKey: TranslationKey }[] = [
    { value: 1, labelKey: 'wf.weekday.mon' },
    { value: 2, labelKey: 'wf.weekday.tue' },
    { value: 3, labelKey: 'wf.weekday.wed' },
    { value: 4, labelKey: 'wf.weekday.thu' },
    { value: 5, labelKey: 'wf.weekday.fri' },
    { value: 6, labelKey: 'wf.weekday.sat' },
    { value: 0, labelKey: 'wf.weekday.sun' }
  ];

  protected readonly hours = Array.from({ length: 24 }, (_, i) => i);
  protected readonly minutes = Array.from({ length: 60 }, (_, i) => i);
  protected readonly monthDays: (number | 'L')[] = [...Array.from({ length: 31 }, (_, i) => i + 1), 'L'];
  protected readonly skipsShortMonths = computed(() => Number(this.schedule().monthDay) >= 29);
  protected readonly pad2 = (n: number) => String(n).padStart(2, '0');

  // placeholder letterale per l'hint (evita che il template lo interpreti come interpolazione)
  protected readonly recordPlaceholder = computed(() => this.i18n.t('wfEditor.recordPlaceholder'));

  protected readonly selected = signal<string | null>(null);
  protected readonly connecting = signal<{ node: string; handle: string } | null>(null);
  private readonly presetOverride = signal<{ nodeId: string; preset: SchedulePreset } | null>(null);

  // stato di trascinamento, imperativo: non serve reattività, cambia a ogni pointermove
  private drag: { id: string; dx: number; dy: number } | null = null;

  protected readonly selectedNode = computed(() =>
    this.value().nodes.find((n) => n.id === this.selected()) ?? null
  );

  // data del nodo selezionato tipizzato lasco, per accessi comodi dall'inspector nel template
  protected readonly selectedData = computed<Record<string, any>>(
    () => (this.selectedNode()?.data ?? {}) as Record<string, any>
  );

  protected readonly unknownObjectKey = computed(() => {
    const key = this.selectedData()['objectKey'] as string | undefined;
    return key && !this.objectTypes().some((t) => t.key === key) ? key : null;
  });

  protected readonly schedule = computed<ScheduleValues & { raw: string }>(() => {
    const raw = String(this.selectedData()['cron'] ?? '');
    const parsed = parseSchedule(raw);
    const override = this.presetOverride();
    const preset = override && override.nodeId === this.selected() ? override.preset : parsed.preset;
    return { ...parsed, preset, raw };
  });

  // archi precompilati in path SVG (curva di Bézier) con colore in base all'handle sorgente
  protected readonly edgePaths = computed(() => {
    const g = this.value();
    const out: { id: string; d: string; color: string }[] = [];
    for (const e of g.edges) {
      const s = g.nodes.find((n) => n.id === e.source);
      const t = g.nodes.find((n) => n.id === e.target);
      if (!s || !t) continue;
      const p1 = this.handlePos(s, e.sourceHandle ?? 'out');
      const p2 = { x: t.x + NODE_W / 2, y: t.y };
      const color = e.sourceHandle === 'false' ? 'var(--color-error)' : e.sourceHandle === 'true' ? 'var(--color-success)' : 'var(--field-line)';
      out.push({ id: e.id, color, d: `M${p1.x},${p1.y} C${p1.x},${p1.y + 50} ${p2.x},${p2.y - 50} ${p2.x},${p2.y}` });
    }
    return out;
  });

  protected paletteFor(type: WfNodeType): PaletteItem | undefined {
    return this.palette.find((p) => p.type === type);
  }

  protected nodeIcon(n: WfNode): unknown {
    return n.type === 'trigger' ? Play : this.paletteFor(n.type)?.icon;
  }

  protected nodeColor(n: WfNode): string {
    return n.type === 'trigger' ? 'var(--color-base-content)' : this.paletteFor(n.type)?.color ?? 'var(--color-base-content)';
  }

  protected handlePos(n: WfNode, handle: string): { x: number; y: number } {
    const hs = this.handles[n.type];
    const idx = Math.max(0, hs.indexOf(handle));
    const step = NODE_W / (hs.length + 1);
    return { x: n.x + step * (idx + 1), y: n.y + NODE_H };
  }

  protected nodeTitle(n: WfNode): string {
    const d = n.data as Record<string, any>;
    switch (n.type) {
      case 'trigger': return this.triggerTitle(d);
      case 'action': return this.actionTitle(d['type'] as string | undefined);
      case 'delay': return this.i18n.t('wf.node.delayTitle', { ms: d['ms'] ?? 0 });
      case 'loop': return this.i18n.t('wf.node.loopTitle', { field: d['field'] ?? '…' });
      case 'condition': return this.i18n.t('wf.node.condition');
      default: return n.type;
    }
  }

  private triggerTitle(d: Record<string, any>): string {
    const type = d['type'] as string | undefined;
    const key = type ? TRIGGER_LABEL_KEYS[type] : undefined;
    const event = key ? this.i18n.t(key) : this.i18n.t('wf.node.trigger');
    const objectKey = d['objectKey'] as string | undefined;
    if (!objectKey) return event;
    const typeDef = this.objectTypes().find((t) => t.key === objectKey);
    return typeDef ? `${event} · ${labelOf(typeDef)}` : event;
  }

  private actionTitle(type: string | undefined): string {
    return type && this.actionTypes.includes(type)
      ? this.i18n.enumLabel('wfAction', type)
      : this.i18n.t('wf.node.action');
  }

  protected addNode(type: WfNodeType): void {
    const n: WfNode = {
      id: uid(),
      type,
      x: 60 + Math.random() * 200,
      y: 120 + Math.random() * 200,
      data: type === 'action' ? { type: 'notify_user' } : {}
    };
    const g = this.value();
    this.value.set({ ...g, nodes: [...g.nodes, n] });
    this.selected.set(n.id);
  }

  protected removeNode(id: string): void {
    if (id === 'trigger') return;
    const g = this.value();
    this.value.set({
      nodes: g.nodes.filter((n) => n.id !== id),
      edges: g.edges.filter((e) => e.source !== id && e.target !== id)
    });
    this.selected.set(null);
  }

  protected patchSelected(data: Record<string, unknown>): void {
    const id = this.selected();
    if (!id) return;
    const g = this.value();
    this.value.set({
      ...g,
      nodes: g.nodes.map((n) => (n.id === id ? { ...n, data: { ...n.data, ...data } } : n))
    });
  }

  protected setObjectKey(value: string): void {
    const id = this.selected();
    if (!id) return;
    const g = this.value();
    this.value.set({
      ...g,
      nodes: g.nodes.map((n) => {
        if (n.id !== id) return n;
        const data = { ...n.data };
        if (value) data['objectKey'] = value;
        else delete data['objectKey'];
        return { ...n, data };
      })
    });
  }

  protected onHandleClick(nodeId: string, handle: string): void {
    this.connecting.set({ node: nodeId, handle });
  }

  protected isConnecting(nodeId: string, handle: string): boolean {
    const c = this.connecting();
    return c?.node === nodeId && c?.handle === handle;
  }

  protected cancelConnect(): void {
    this.connecting.set(null);
  }

  // click su un blocco: se sto collegando, crea l'arco (uno solo per handle sorgente); altrimenti
  // seleziona il blocco per configurarlo
  protected onNodeClick(nodeId: string): void {
    const c = this.connecting();
    if (c && c.node !== nodeId) {
      const g = this.value();
      const edges = g.edges.filter((e) => !(e.source === c.node && (e.sourceHandle ?? 'out') === c.handle));
      edges.push({ id: uid(), source: c.node, target: nodeId, sourceHandle: c.handle });
      this.value.set({ ...g, edges });
      this.connecting.set(null);
    } else {
      this.selected.set(nodeId);
      this.ensureScheduleCron();
    }
  }

  protected setTriggerType(value: string): void {
    this.presetOverride.set(null);
    if (value === 'schedule' && !String(this.selectedData()['cron'] ?? '').trim()) {
      this.patchSelected({ type: value, cron: scheduleCron('daily', DEFAULT_HOUR, DEFAULT_MINUTE, DEFAULT_WEEKDAY, DEFAULT_MONTH_DAY) });
    } else {
      this.patchSelected({ type: value });
    }
  }

  protected setSchedulePreset(value: string): void {
    const nodeId = this.selected();
    if (!nodeId) return;
    const preset = value as SchedulePreset;
    this.presetOverride.set({ nodeId, preset });
    if (preset === 'custom') return;
    const s = this.schedule();
    this.patchSelected({ cron: scheduleCron(preset, s.hour, s.minute, s.weekday, s.monthDay) });
  }

  protected updateSchedule(field: 'hour' | 'minute' | 'weekday' | 'monthDay', value: string): void {
    const s = this.schedule();
    if (s.preset === 'custom') return;
    const next = { ...s, [field]: value === 'L' ? value : Number(value) };
    this.patchSelected({ cron: scheduleCron(s.preset, next.hour, next.minute, next.weekday, next.monthDay) });
  }

  protected setCustomCron(event: Event): void {
    this.patchSelected({ cron: this.val(event) });
  }

  private ensureScheduleCron(): void {
    const node = this.selectedNode();
    if (!node || node.type !== 'trigger') return;
    if (node.data['type'] === 'schedule' && !String(node.data['cron'] ?? '').trim()) {
      this.patchSelected({ cron: scheduleCron('daily', DEFAULT_HOUR, DEFAULT_MINUTE, DEFAULT_WEEKDAY, DEFAULT_MONTH_DAY) });
    }
  }

  protected onPointerDown(n: WfNode, e: PointerEvent): void {
    const pt = this.canvasPoint(e);
    this.drag = { id: n.id, dx: pt.x - n.x, dy: pt.y - n.y };
  }

  protected onPointerMove(e: PointerEvent): void {
    if (!this.drag) return;
    const pt = this.canvasPoint(e);
    const id = this.drag.id;
    const x = Math.max(0, pt.x - this.drag.dx);
    const y = Math.max(0, pt.y - this.drag.dy);
    const g = this.value();
    this.value.set({ ...g, nodes: g.nodes.map((n) => (n.id === id ? { ...n, x, y } : n)) });
  }

  protected onPointerUp(): void {
    this.drag = null;
  }

  // config dell'azione (tutto tranne `type`) serializzata per la textarea dell'inspector
  protected actionConfigJson(): string {
    const rest = { ...this.selectedData() };
    delete rest['type'];
    return JSON.stringify(rest, null, 2);
  }

  protected onActionConfigInput(raw: string): void {
    try {
      const parsed = JSON.parse(raw || '{}') as Record<string, unknown>;
      this.patchSelected(parsed);
    } catch {
      // JSON momentaneamente invalido mentre si digita: si ignora finché non torna valido
    }
  }

  // legge il valore di un input/select/textarea da un evento del DOM
  protected val(e: Event): string {
    return (e.target as HTMLInputElement | HTMLSelectElement | HTMLTextAreaElement).value;
  }

  private canvasPoint(e: PointerEvent): { x: number; y: number } {
    const el = this.canvas().nativeElement;
    const rect = el.getBoundingClientRect();
    return { x: e.clientX - rect.left + el.scrollLeft, y: e.clientY - rect.top + el.scrollTop };
  }
}

function uid(): string {
  return Math.random().toString(36).slice(2, 9);
}
