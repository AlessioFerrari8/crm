import { Component, inject, input, output } from '@angular/core';
import { I18nService } from '../../services/i18n';
import { UiDialog } from '../ui/dialog';

// pannello laterale
@Component({
  selector: 'app-drawer',
  standalone: true,
  imports: [UiDialog],
  templateUrl: './drawer.html'
})
export class Drawer {
  protected readonly i18n = inject(I18nService);

  readonly open = input(false);
  readonly title = input('');
  readonly close = output<void>();
}
