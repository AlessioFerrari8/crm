import { Component, input } from '@angular/core';

// il segno: un filo col suo capo libero. Prende il colore del testo intorno
@Component({
  selector: 'app-logo',
  standalone: true,
  host: { class: 'inline-flex shrink-0', 'aria-hidden': 'true' },
  template: `
    <svg [attr.width]="size()" [attr.height]="size()" viewBox="0 0 24 24" fill="none" stroke="currentColor"
         stroke-width="2.5" stroke-linecap="round" stroke-linejoin="round">
      <path d="M8.25 4.25V14.75A6.5 6.5 0 1 0 14.75 8.25H1.75" />
    </svg>
  `
})
export class AppLogo {
  readonly size = input(24);
}
