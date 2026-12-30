import { computed, inject, Injector, runInInjectionContext, Service, signal } from '@angular/core';

import { labelOf } from '../core/label';
import { typeUsed } from '../core/nav';
import { PermissionService } from '../core/permissions';
import { QUICK_CREATE, QUICK_FORMS, QuickCreateContext } from '../core/quick-create';
import { RecordRef } from '../models/customer';
import { MenuItem } from '../components/ui/menu';
import { ObjectType } from '../models/object-type';
import { I18nService } from './i18n';
import { ObjectTypeService } from './object-type.service';

// una finestra di creazione aperta
export interface QuickRequest {
  // una voce di QUICK_FORMS, oppure la chiave di un tipo
  form: string;
  // testo già scritto da chi cercava: diventa il nome
  text?: string;
  // valori che chi ha aperto la finestra sa già, come il record da cui si parte
  data?: Record<string, unknown>;
  // chi ha aperto la finestra vuole indietro il record, invece di andarci
  done?: (record: RecordRef) => void;
}

// Il pulsante "+ Nuovo", da qualunque punto della app
@Service()
export class QuickCreateService implements QuickCreateContext {
  private readonly objectTypes = inject(ObjectTypeService);
  private readonly permissions = inject(PermissionService);
  private readonly i18n = inject(I18nService);
  private readonly injector = inject(Injector);

  // le finestre aperte: da un campo se ne può aprire un'altra sopra
  readonly requests = signal<QuickRequest[]>([]);
  // elenco di tutti i tipi, da "Altro tipo..."
  readonly picking = signal(false);
  // il cliente della scheda aperta: è già scritto nei moduli che ne vogliono uno
  readonly customer = signal<RecordRef | null>(null);

  readonly types = computed(() => (this.objectTypes.objects() ?? []).filter((o) => o.menuVisible !== false && typeUsed(o.key, this.permissions) && this.type(o.key)));

  readonly items = computed<MenuItem[]>(() => {
    const entries: MenuItem[] = QUICK_CREATE.filter((e) => e.when(this)).map((e) => ({
      label: e.labelKey ? this.i18n.t(e.labelKey) : labelOf(this.type(e.type ?? e.id)),
      icon: e.icon,
      run: () => runInInjectionContext(this.injector, () => e.open(this))
    }));
    if (this.types().length > 0) entries.push({ label: this.i18n.t('quick.otherType'), run: () => this.picking.set(true) });
    return entries;
  });

  type(key: string): ObjectType | null {
    return (this.objectTypes.objects() ?? []).find((o) => o.key === key && o.enabled && this.permissions.can(key, 'write')) ?? null;
  }

  openForm(form: string): void {
    this.open({ form });
  }

  open(request: QuickRequest): void {
    this.requests.update((list) => [...list, request]);
  }

  close(request: QuickRequest): void {
    this.requests.update((list) => list.filter((r) => r !== request));
  }

  canOpen(form: string): boolean {
    return this.type(QUICK_FORMS[form]?.type ?? form) !== null;
  }
}
