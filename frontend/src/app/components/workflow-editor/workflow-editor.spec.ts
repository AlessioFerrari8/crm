import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { describe, expect, it } from 'vitest';

import { WfGraph } from '../../models/workflow-graph';
import { I18nService } from '../../services/i18n';
import { WorkflowEditor } from './workflow-editor';

describe('workflow editor schedule', () => {
  let fixture: ComponentFixture<WorkflowEditor>;

  const setup = (data: Record<string, unknown>, types: unknown[] = []) => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    TestBed.inject(I18nService).use('it');
    fixture = TestBed.createComponent(WorkflowEditor);
    const graph: WfGraph = {
      nodes: [{ id: 'trigger', type: 'trigger', x: 0, y: 0, data }],
      edges: []
    };
    fixture.componentRef.setInput('value', graph);
    const http = TestBed.inject(HttpTestingController);
    http.expectOne((r) => r.url.endsWith('/api/objects')).flush(types);
    fixture.detectChanges();
    (fixture.nativeElement as HTMLElement).querySelector<HTMLElement>('.cursor-move')!.click();
    fixture.detectChanges();
  };

  const root = () => fixture.nativeElement as HTMLElement;
  const data = () => fixture.componentInstance.value().nodes.find((n) => n.id === 'trigger')!.data;

  const control = <T extends HTMLSelectElement | HTMLInputElement>(label: string): T => {
    const title = [...root().querySelectorAll('label')].find((l) => l.textContent?.trim() === label);
    return title!.parentElement!.querySelector('select,input') as T;
  };

  const choose = (label: string, value: string) => {
    const select = control<HTMLSelectElement>(label);
    select.value = value;
    select.dispatchEvent(new Event('change'));
    fixture.detectChanges();
  };

  it('builds the cron from the simple choices and opens a hand-written one as custom', () => {
    setup({ type: 'record.created' });
    choose('Evento', 'schedule');
    expect(data()['cron']).toBe('0 7 * * *');
    expect(control<HTMLSelectElement>('Ripetizione').value).toBe('daily');

    choose('Ora', '9');
    choose('Minuti', '30');
    expect(data()['cron']).toBe('30 9 * * *');

    choose('Ripetizione', 'weekly');
    expect(data()['cron']).toBe('30 9 * * 1');
    choose('Giorno della settimana', '5');
    expect(data()['cron']).toBe('30 9 * * 5');

    choose('Ripetizione', 'monthly');
    expect(data()['cron']).toBe('30 9 1 * *');
    choose('Giorno del mese', '15');
    expect(data()['cron']).toBe('30 9 15 * *');

    choose('Ripetizione', 'custom');
    const cron = control<HTMLInputElement>('Orario (cron)');
    expect(cron.value).toBe('30 9 15 * *');
    cron.value = '*/10 * * * *';
    cron.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    expect(data()['cron']).toBe('*/10 * * * *');
  });

  it('reads an existing simple cron without changing it', () => {
    setup({ type: 'schedule', cron: '15 6 * * *' });
    expect(control<HTMLSelectElement>('Evento').value).toBe('schedule');
    expect(control<HTMLSelectElement>('Ripetizione').value).toBe('daily');
    expect(control<HTMLSelectElement>('Ora').value).toBe('6');
    expect(control<HTMLSelectElement>('Minuti').value).toBe('15');
    expect(data()['cron']).toBe('15 6 * * *');
  });

  it('opens a cron outside the choices as custom and keeps it', () => {
    setup({ type: 'schedule', cron: '0 5 * * 1,3,5' });
    expect(control<HTMLSelectElement>('Ripetizione').value).toBe('custom');
    expect(control<HTMLInputElement>('Orario (cron)').value).toBe('0 5 * * 1,3,5');
    expect(data()['cron']).toBe('0 5 * * 1,3,5');
  });

  it('offers the last day of the month and warns that short months skip 29-31', () => {
    setup({ type: 'record.created' });
    choose('Evento', 'schedule');
    choose('Ripetizione', 'monthly');
    choose('Giorno del mese', '31');
    expect(data()['cron']).toBe('0 7 31 * *');
    expect(root().textContent).toContain('I mesi più corti vengono saltati');

    choose('Giorno del mese', 'L');
    expect(data()['cron']).toBe('0 7 L * *');
    expect(root().textContent).not.toContain('I mesi più corti vengono saltati');
  });

  it('reads an existing last-day monthly cron as monthly', () => {
    setup({ type: 'schedule', cron: '15 6 L * *' });
    expect(control<HTMLSelectElement>('Ripetizione').value).toBe('monthly');
    expect(control<HTMLSelectElement>('Giorno del mese').value).toBe('L');
    expect(data()['cron']).toBe('15 6 L * *');
  });

  it('shows readable names for the event, the action and the record type', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    TestBed.inject(I18nService).use('it');
    fixture = TestBed.createComponent(WorkflowEditor);
    const graph: WfGraph = {
      nodes: [
        { id: 'trigger', type: 'trigger', x: 0, y: 0, data: { type: 'record.created', objectKey: 'client' } },
        { id: 'a1', type: 'action', x: 0, y: 140, data: { type: 'notify_user', title: 'Ciao' } }
      ],
      edges: []
    };
    fixture.componentRef.setInput('value', graph);
    TestBed.inject(HttpTestingController).expectOne((r) => r.url.endsWith('/api/objects')).flush([
      {
        key: 'client',
        label: 'Cliente',
        pluralLabel: 'Clienti',
        labels: { it: { one: 'Cliente', many: 'Clienti' }, en: { one: 'Customer', many: 'Customers' } }
      }
    ]);
    fixture.detectChanges();
    const root = fixture.nativeElement as HTMLElement;
    expect(root.textContent).toContain('Record creato · Cliente');
    expect(root.textContent).toContain('Notifica utente');
    expect(root.textContent).not.toContain('record.created');
    expect(root.textContent).not.toContain('notify_user');

    root.querySelector<HTMLElement>('.cursor-move')!.click();
    fixture.detectChanges();
    expect(root.textContent).toContain('Tipo di scheda');
    expect(root.textContent).not.toContain('Object key');
    const typeSelect = [...root.querySelectorAll('label')]
      .find((l) => l.textContent?.trim() === 'Tipo di scheda')!.parentElement!.querySelector('select')!;
    expect(typeSelect.value).toBe('client');
    expect(typeSelect.textContent).toContain('Cliente');

    root.querySelectorAll<HTMLElement>('.cursor-move')[1].click();
    fixture.detectChanges();
    expect(root.textContent).toContain('Impostazioni azione');
    expect(root.textContent).not.toContain('Config (JSON)');
    expect(root.querySelector('textarea')!.value).toContain('"title": "Ciao"');
    expect(root.textContent).not.toContain('notify_user');
  });
});
