import { Component, DestroyRef, ElementRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import { Subject, catchError, forkJoin, of, startWith, switchMap } from 'rxjs';

import { UiButton } from '../../../components/ui/button';
import { UiSpinner } from '../../../components/ui/spinner';
import { pluralOf } from '../../../core/label';
import { Permission, PermScope, Role, UserSummary } from '../../../models/admin';
import { ObjectType } from '../../../models/object-type';
import { AdminService } from '../../../services/admin.service';
import { AuthService } from '../../../services/auth.service';
import { ConfirmService } from '../../../services/confirm.service';
import { I18nService, TranslationKey } from '../../../services/i18n';
import { ObjectTypeService } from '../../../services/object-type.service';
import {
  Area,
  Level,
  PermissionMap,
  Reach,
  SYSTEM_RESOURCES,
  actorOf,
  areaLevel,
  areaReach,
  buildAreas,
  canGive,
  differs,
  levelOfRow,
  lockOf,
  peopleWith,
  rowOf,
  sortRoles,
  toMap,
  withLevel,
  withReach
} from './role-words';

type Flag = 'canRead' | 'canWrite' | 'canExecute';

// Ruoli a parole: cosa vede e cambia ciascuno, area per area. La tabella completa sta sotto "Avanzate"
@Component({
  selector: 'app-roles-tab',
  standalone: true,
  imports: [UiButton, UiSpinner],
  templateUrl: './roles-tab.html'
})
export class RolesTab {
  protected readonly i18n = inject(I18nService);
  private readonly admin = inject(AdminService);
  private readonly objectTypeService = inject(ObjectTypeService);
  private readonly confirmService = inject(ConfirmService);
  private readonly user = inject(AuthService).user;
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly levels: Level[] = ['none', 'view', 'edit', 'run'];
  protected readonly reaches: Reach[] = ['all', 'own'];
  protected readonly flags: Flag[] = ['canRead', 'canWrite', 'canExecute'];
  protected readonly groups = ['data', 'program'] as const;

  private readonly reload$ = new Subject<void>();
  private readonly data = toSignal(
    this.reload$.pipe(
      startWith(undefined),
      switchMap(() =>
        forkJoin({
          roles: this.admin.listRoles().pipe(catchError(() => of<Role[]>([]))),
          users: this.admin.listUsers().pipe(catchError(() => of<UserSummary[] | null>(null)))
        })
      )
    )
  );
  private readonly types = toSignal(this.objectTypeService.load().pipe(catchError(() => of<ObjectType[]>([]))), {
    initialValue: [] as ObjectType[]
  });

  protected readonly loading = computed(() => !this.data());
  protected readonly roles = computed(() => sortRoles(this.data()?.roles ?? []));
  private readonly actor = computed(() => actorOf(this.user()?.roles ?? [], this.roles()));

  protected readonly areas = computed(() =>
    buildAreas(this.types(), {
      customers: this.i18n.t('nav.group.customers'),
      lists: this.i18n.t('roles.area.lists'),
      type: pluralOf,
      system: (r) => this.i18n.enumLabel('resource', r)
    })
  );
  // per la tabella completa: tutti i tipi, anche spenti o fuori dal menu, più le risorse del programma
  protected readonly resources = computed(() => [
    ...this.types().map((t) => ({ key: t.key, name: pluralOf(t) })),
    ...SYSTEM_RESOURCES.map((key) => ({ key, name: this.i18n.enumLabel('resource', key) }))
  ]);

  protected readonly openId = signal<string | null>(null);
  protected readonly open = computed(() => this.roles().find((r) => r.id === this.openId()) ?? null);
  protected readonly lock = computed(() => {
    const role = this.open();
    return role ? lockOf(this.actor(), role) : null;
  });
  private readonly saved = computed(() => toMap(this.open()?.permissions ?? []));
  private readonly edited = signal<PermissionMap>({});
  protected readonly current = computed<PermissionMap>(() => ({ ...this.saved(), ...this.edited() }));
  private readonly changedRows = computed(() =>
    Object.values(this.edited()).filter((p) => differs(p, rowOf(this.saved(), p.resource)))
  );
  protected readonly saving = signal(false);

  // le modifiche dette a parole, una riga per area
  protected readonly changes = computed<string[]>(() => {
    const rest = new Set(this.changedRows().map((p) => p.resource));
    const lines: string[] = [];
    for (const area of this.areas()) {
      const words = (map: PermissionMap) => {
        const level = areaLevel(area, map);
        const text = this.i18n.t(level ? (`roles.level.${level}` as TranslationKey) : 'roles.custom');
        if (level === 'none' || area.scoped.length === 0) return text;
        const reach = areaReach(area, map);
        return `${text}, ${this.i18n.t(reach ? (`roles.reach.${reach}` as TranslationKey) : 'roles.custom').toLowerCase()}`;
      };
      const from = words(this.saved());
      const to = words(this.current());
      if (from === to) continue;
      area.resources.forEach((r) => rest.delete(r));
      lines.push(this.i18n.t('roles.change', { area: area.name, from, to }));
    }
    for (const r of this.resources().filter((x) => rest.has(x.key))) {
      lines.push(this.i18n.t('roles.changeAdvanced', { area: r.name }));
    }
    return lines;
  });

  protected areasOf(group: Area['group']): Area[] {
    return this.areas().filter((a) => a.group === group);
  }

  protected name(role: Role): string {
    return role.system ? this.i18n.enumLabel('role', role.key) : role.label;
  }

  protected description(role: Role): string {
    return role.system ? this.i18n.enumLabel('roles.about', role.key) : this.i18n.t('roles.about.custom');
  }

  protected people(role: Role): string {
    const users = this.data()?.users;
    if (!users) return '';
    const n = peopleWith(users, role.key);
    return n === 1 ? this.i18n.t('roles.people.one') : this.i18n.t('roles.people.many', { n });
  }

  protected level(area: Area): Level | null {
    return areaLevel(area, this.current());
  }

  // quando dentro l'area i livelli sono diversi, li dice uno per uno
  protected levelWords(area: Area): string {
    return area.resources
      .map((key) => {
        const level = levelOfRow(rowOf(this.current(), key), area.runnable);
        const words = this.i18n.t(level ? (`roles.level.${level}` as TranslationKey) : 'roles.custom');
        return `${this.resources().find((r) => r.key === key)?.name ?? key}: ${words.toLowerCase()}`;
      })
      .join('; ');
  }

  protected reach(area: Area): Reach | null {
    return areaReach(area, this.current());
  }

  protected levelsOf(area: Area): Level[] {
    return area.runnable ? this.levels : this.levels.slice(0, 3);
  }

  protected levelAllowed(area: Area, level: Level): boolean {
    return withLevel(area, this.current(), level).every((p) => canGive(this.actor(), p));
  }

  protected reachAllowed(area: Area, reach: Reach): boolean {
    return withReach(area, this.current(), reach).every((p) => canGive(this.actor(), p));
  }

  protected setLevel(area: Area, level: string): void {
    this.edit(withLevel(area, this.current(), level as Level, this.saved()));
  }

  protected setReach(area: Area, reach: string): void {
    this.edit(withReach(area, this.current(), reach as Reach));
  }

  protected row(resource: string): Permission {
    return rowOf(this.current(), resource);
  }

  protected flagAllowed(resource: string, flag: Flag): boolean {
    const row = this.row(resource);
    return row[flag] || canGive(this.actor(), { ...row, [flag]: true });
  }

  protected toggleFlag(resource: string, flag: Flag): void {
    const row = this.row(resource);
    this.edit([{ ...row, [flag]: !row[flag] }]);
  }

  protected scopeAllowed(resource: string, scope: PermScope): boolean {
    return canGive(this.actor(), { ...this.row(resource), scope });
  }

  protected setScope(resource: string, scope: string): void {
    this.edit([{ ...this.row(resource), scope: scope as PermScope }]);
  }

  private edit(rows: Permission[]): void {
    this.edited.update((map) => ({ ...map, ...toMap(rows) }));
  }

  // apre o chiude un ruolo; le modifiche non salvate si perdono solo dopo conferma
  protected async toggle(role: Role): Promise<void> {
    if (this.changedRows().length && !(await this.confirmService.ask(this.i18n.t('roles.confirmDiscard')))) return;
    this.edited.set({});
    this.openId.update((id) => (id === role.id ? null : role.id));
  }

  protected escape(role: Role): void {
    if (this.openId() !== role.id || this.changedRows().length) return;
    this.openId.set(null);
    this.host.nativeElement.querySelector<HTMLElement>(`[data-role="${role.id}"]`)?.focus();
  }

  protected discard(): void {
    this.edited.set({});
  }

  protected save(): void {
    const role = this.open();
    const rows = this.changedRows();
    if (!role || !rows.length || this.saving()) return;
    this.saving.set(true);
    this.admin
      .setRolePermissions(role.id, rows)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (updated) => {
          this.saving.set(false);
          // la risposta è il ruolo aggiornato: resta a video mentre si ricarica
          this.edited.set(toMap(updated.permissions));
          this.reload$.next();
        },
        error: () => this.saving.set(false)
      });
  }

  // ── creazione / eliminazione ────────────────────────────────────────────────
  protected readonly creating = signal(false);
  protected readonly newName = signal('');
  protected readonly newKey = computed(() =>
    this.newName()
      .toLowerCase()
      .normalize('NFD')
      .replace(/\p{M}/gu, '')
      .replace(/[^a-z0-9]+/g, '_')
      .replace(/^_|_$/g, '')
  );

  protected startCreate(): void {
    this.newName.set('');
    this.creating.set(true);
  }

  protected create(event: Event): void {
    event.preventDefault();
    const key = this.newKey();
    if (!key) return;
    this.admin
      .createRole(key, this.newName().trim())
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe((role) => {
        this.creating.set(false);
        this.edited.set({});
        this.openId.set(role.id);
        this.reload$.next();
      });
  }

  protected remove(role: Role): void {
    this.confirmService.ask(this.i18n.t('roles.confirmDelete', { label: role.label })).then((ok) => {
      if (!ok) return;
      this.admin
        .removeRole(role.id)
        .pipe(takeUntilDestroyed(this.destroyRef))
        .subscribe(() => {
          this.openId.set(null);
          this.reload$.next();
        });
    });
  }

  protected val(e: Event): string {
    return (e.target as HTMLInputElement | HTMLSelectElement).value;
  }
}
