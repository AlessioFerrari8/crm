import {
  AfterViewInit,
  Component,
  ElementRef,
  OnDestroy,
  effect,
  inject,
  input,
  viewChild
} from '@angular/core';
import { Chart, ChartConfiguration, registerables } from 'chart.js';

import { ThemeService } from '../../services/theme.service';

// chart creato direttamente con js
// niente wrapper angular 
Chart.register(...registerables);

// i colori delle serie, nell'ordine in cui si usano. Stanno nel tema, scelti a coppie vicine che anche un daltonico distingue
export const CHART_PALETTE = [1, 2, 3, 4, 5, 6, 7, 8].map((n) => `var(--chart-${n})`);

// la tela non conosce le variabili CSS: qui diventano i valori del tema in uso
function themed<T>(value: T, style: CSSStyleDeclaration): T {
  if (typeof value === 'string') return value.replace(/^var\((--[\w-]+)\)$/, (_, name) => style.getPropertyValue(name).trim()) as T;
  return (Array.isArray(value) ? value.map((v) => themed(v, style)) : value) as T;
}

@Component({
  selector: 'app-chart',
  standalone: true,
  templateUrl: './chart.html'
})
export class ChartComponent implements AfterViewInit, OnDestroy {
  // configurazione iniziale con "tela" di disegno
  readonly config = input.required<ChartConfiguration>();
  private readonly canvas = viewChild.required<ElementRef<HTMLCanvasElement>>('canvas');

  private readonly theme = inject(ThemeService).theme;

  // variabili
  private chart?: Chart;
  private viewReady = false;

  constructor() {
    // quando cambia config, cambia anche il disesgno
    effect(() => {
      const cfg = this.config();
      this.theme();
      if (this.viewReady) this.render(cfg);
    });
  }

  ngAfterViewInit(): void {
    this.viewReady = true;
    this.render(this.config());
  }

  ngOnDestroy(): void {
    this.chart?.destroy();
  }

  private render(config: ChartConfiguration): void {
    this.chart?.destroy();
    const style = getComputedStyle(this.canvas().nativeElement);
    Chart.defaults.color = style.getPropertyValue('--chart-ink').trim();
    Chart.defaults.borderColor = style.getPropertyValue('--chart-grid').trim();
    Chart.defaults.font.family = style.fontFamily;
    // copie: Chart.js scrive gli assi dentro le opzioni che riceve, e chi le condivide se li ritrova
    const surface = style.getPropertyValue('--color-base-100').trim();
    // fra uno spicchio e l'altro si vede il fondo
    const datasets = config.data.datasets.map((d) => ({
      borderColor: surface,
      ...Object.fromEntries(Object.entries(d).map(([k, v]) => [k, k === 'data' ? v : themed(v, style)]))
    }));
    this.chart = new Chart(this.canvas().nativeElement, { ...config, options: { ...config.options }, data: { ...config.data, datasets } } as ChartConfiguration);
  }
}
