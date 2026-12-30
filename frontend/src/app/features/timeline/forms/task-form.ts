import { Component, computed, inject, input } from '@angular/core';

import { UiUserPicker } from '../../../components/ui/user-picker';
import { RecordContext } from '../../../core/record-context';
import { AuthService } from '../../../services/auth.service';
import { I18nService } from '../../../services/i18n';
import { ObjectTypeService } from '../../../services/object-type.service';
import { RecordsService } from '../../../services/records.service';
import { aboutOf, nextMorning, relationsOf, taskData, TaskForm as Fields } from '../composer-dto';
import { ComposerFooter } from '../composer-footer';
import { ComposerState } from '../composer-state';
import { ComposerForm } from '../composer-tabs';

@Component({
  selector: 'app-task-form',
  imports: [ComposerFooter, UiUserPicker],
  templateUrl: './task-form.html'
})
export class TaskForm implements ComposerForm {
  protected readonly i18n = inject(I18nService);
  private readonly records = inject(RecordsService);
  private readonly composer = inject(ComposerState);
  private readonly types = inject(ObjectTypeService).objects;
  private readonly user = inject(AuthService).user;

  readonly ctx = input.required<RecordContext>();
  protected readonly form = this.composer.form<Fields>('task', { title: '', due: '', assignee: null });
  protected readonly me = computed(() => this.user()?.userId ?? null);
  protected readonly morning = nextMorning(new Date());

  protected set(part: Partial<Fields>): void {
    this.form.update((f) => ({ ...f, ...part }));
  }

  protected save(): void {
    if (!this.form().title.trim()) return;
    const relations = relationsOf(this.types()?.find((t) => t.key === 'task'), aboutOf(this.ctx()));
    this.composer.send('task', this.records.create('task', { data: taskData(this.form(), relations, this.me(), new Date()) }), 'timeline.task.saved');
  }
}
