import { Component, computed, inject, input } from '@angular/core';
import { toObservable, toSignal } from '@angular/core/rxjs-interop';
import { catchError, map, of, switchMap } from 'rxjs';

import { UiUserPicker } from '../../../components/ui/user-picker';
import { fromLocalInput, toLocalInput } from '../../../core/date-time';
import { RecordContext } from '../../../core/record-context';
import { AuthService } from '../../../services/auth.service';
import { I18nService } from '../../../services/i18n';
import { ObjectTypeService } from '../../../services/object-type.service';
import { RecordsService } from '../../../services/records.service';
import { ActivitiesService } from '../activities.service';
import { aboutOf, meetingActivity, meetingEvent, MeetingForm as Fields, nextHour, relationsOf } from '../composer-dto';
import { ComposerFooter } from '../composer-footer';
import { ComposerState } from '../composer-state';
import { canPlan, ComposerForm } from '../composer-tabs';
import { dayWords, parseAt, timeOf } from '../timeline-view';
import { MinutesField } from './minutes-field';
import { NextStepField } from './next-step-field';
import { peopleOf } from './people';
import { PersonField } from './person-field';

// Una riunione sola, da fare o fatta: lo decide la data. Aperta da un evento del calendario, è il suo esito
@Component({
  selector: 'app-meeting-form',
  imports: [ComposerFooter, MinutesField, NextStepField, PersonField, UiUserPicker],
  templateUrl: './meeting-form.html'
})
export class MeetingForm implements ComposerForm {
  protected readonly i18n = inject(I18nService);
  private readonly records = inject(RecordsService);
  private readonly activities = inject(ActivitiesService);
  protected readonly composer = inject(ComposerState);
  private readonly types = inject(ObjectTypeService).objects;
  private readonly user = inject(AuthService).user;

  readonly ctx = input.required<RecordContext>();
  protected readonly form = this.composer.form<Fields>('meeting', {
    who: null, when: '', minutes: '', subject: '', place: '', assignee: null, text: '', next: '', nextAt: ''
  });
  protected readonly people = peopleOf(this.ctx);
  protected readonly person = computed(() => this.form().who ?? this.people.usual());
  protected readonly me = computed(() => this.user()?.userId ?? null);
  protected readonly canPlan = computed(() => canPlan(this.ctx()));

  protected readonly event = toSignal(
    toObservable(this.composer.event).pipe(
      switchMap((id) => (id ? this.records.findOne('calendar_event', id).pipe(map((r) => r.record), catchError(() => of(null))) : of(null)))
    ),
    { initialValue: null }
  );
  protected readonly eventWhen = computed(() => {
    const start = this.event()?.data['start'];
    return typeof start === 'string' ? this.i18n.t('timeline.atTime', { day: dayWords(parseAt(start), new Date()), time: timeOf(start) }) : '';
  });

  private readonly now = toLocalInput(new Date().toISOString());
  // senza il calendario si può solo raccontare quella che c'è già stata
  protected readonly latest = computed(() => (this.ctx().canWrite('calendar_event') ? null : this.now));
  protected readonly when = computed(() => this.form().when || (this.latest() ?? nextHour(new Date())));
  protected readonly planning = computed(() => !this.composer.event() && Date.parse(fromLocalInput(this.when())) > Date.now());
  protected readonly minutes = computed(() => this.form().minutes || (this.planning() ? '60' : this.eventMinutes()));
  protected readonly textLabel = computed(() => this.i18n.t(this.planning() ? 'timeline.meeting.about' : 'timeline.howWasIt'));
  protected readonly proposedTitle = computed(() =>
    this.i18n.t('timeline.meeting.with', { who: this.people.list().find((p) => p.id === this.person())?.title ?? this.ctx().record()?.title ?? '' })
  );

  protected set(part: Partial<Fields>): void {
    this.form.update((f) => ({ ...f, ...part }));
  }

  protected save(): void {
    const about = aboutOf(this.ctx());
    const form = { ...this.form(), when: this.when(), minutes: this.minutes() };
    if (this.planning()) {
      const relations = relationsOf(this.types()?.find((t) => t.key === 'calendar_event'), about, this.person());
      this.composer.send('meeting', this.records.create('calendar_event', { data: meetingEvent(form, relations, this.proposedTitle(), this.me()) }), 'timeline.meeting.planned');
    } else {
      this.composer.send('meeting', this.activities.create(meetingActivity(form, about, this.person(), this.composer.event(), new Date())), 'timeline.meeting.saved');
    }
  }

  // quanto è durato lo dice già il calendario, se non era tutto il giorno
  private eventMinutes(): string {
    const { start, end, allDay } = this.event()?.data ?? {};
    const minutes = allDay ? 0 : Math.round((Date.parse(String(end)) - Date.parse(String(start))) / 60_000);
    return minutes > 0 ? String(minutes) : '';
  }
}
