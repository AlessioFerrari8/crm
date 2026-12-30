import { Component, computed, inject, input } from '@angular/core';

import { RecordContext } from '../../../core/record-context';
import { I18nService } from '../../../services/i18n';
import { ActivitiesService } from '../activities.service';
import { aboutOf, callActivity, CallForm as Fields } from '../composer-dto';
import { ComposerFooter } from '../composer-footer';
import { ComposerState } from '../composer-state';
import { canPlan, ComposerForm } from '../composer-tabs';
import { CALL_OUTCOMES } from '../entry-edit';
import { Outcome } from '../timeline.models';
import { MinutesField } from './minutes-field';
import { NextStepField } from './next-step-field';
import { peopleOf } from './people';
import { PersonField } from './person-field';
import { WhenField } from './when-field';

@Component({
  selector: 'app-call-form',
  imports: [ComposerFooter, MinutesField, NextStepField, PersonField, WhenField],
  templateUrl: './call-form.html'
})
export class CallForm implements ComposerForm {
  protected readonly i18n = inject(I18nService);
  private readonly activities = inject(ActivitiesService);
  private readonly composer = inject(ComposerState);
  protected readonly outcomes = CALL_OUTCOMES;

  readonly ctx = input.required<RecordContext>();
  protected readonly form = this.composer.form<Fields>('call', { who: null, outcome: 'answered', text: '', minutes: '', when: '', next: '', nextAt: '' });
  protected readonly people = peopleOf(this.ctx);
  protected readonly person = computed(() => this.form().who ?? this.people.usual());
  protected readonly canPlan = computed(() => canPlan(this.ctx()));

  protected set(part: Partial<Fields>): void {
    this.form.update((f) => ({ ...f, ...part }));
  }

  // "Richiamare" è già il prossimo passo: lo si trova scritto. Cambiando esito se ne va
  protected pick(outcome: Outcome): void {
    const who = this.people.list().find((p) => p.id === this.person())?.title ?? this.ctx().record()?.title ?? '';
    const again = this.i18n.t('timeline.callBack', { who });
    const { next } = this.form();
    this.set({ outcome, next: outcome === 'call_back' ? next || again : next === again ? '' : next });
  }

  protected save(): void {
    this.composer.send('call', this.activities.create(callActivity(this.form(), aboutOf(this.ctx()), this.person(), new Date())), 'timeline.call.saved');
  }
}
