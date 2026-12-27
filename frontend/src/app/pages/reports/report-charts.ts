import { Component, computed, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { ChartConfiguration } from 'chart.js';
import { catchError, forkJoin, of } from 'rxjs';

import { ChartComponent } from '../../components/chart/chart';
import { UiCard } from '../../components/ui/card';
import { AnalyticsService } from '../../services/analytics.service';
import { I18nService } from '../../services/i18n';

const CHART_OPTIONS: ChartConfiguration['options'] = {
  responsive: true,
  maintainAspectRatio: false,
  plugins: { legend: { position: 'bottom' } }
};

// i grafici che stavano nella vecchia home: fatturato, trattative, attività
@Component({
  selector: 'app-report-charts',
  // la pagina Report è una griglia a tre colonne: i grafici le prendono tutte
  host: { class: 'block lg:col-span-3' },
  imports: [ChartComponent, UiCard],
  template: `
    @if (charts(); as list) {
      <h2 class="mt-2 mb-2 text-lg font-semibold">{{ i18n.t('reports.overview') }}</h2>
      <div class="grid grid-cols-1 lg:grid-cols-3 gap-4">
        @for (chart of list; track $index) {
          <ui-card>
            <h3 class="font-semibold mb-2">{{ chart.title }}</h3>
            <app-chart [config]="chart.config" />
          </ui-card>
        }
      </div>
    }
  `
})
export class ReportCharts {
  protected readonly i18n = inject(I18nService);
  private readonly analytics = inject(AnalyticsService);

  private readonly data = toSignal(
    forkJoin({
      revenue: this.analytics.revenue(),
      pipeline: this.analytics.pipeline(),
      activity: this.analytics.activity()
    }).pipe(catchError(() => of(null)))
  );

  protected readonly charts = computed<{ title: string; config: ChartConfiguration }[] | null>(() => {
    const d = this.data();
    if (!d) return null;
    return [
      {
        title: this.i18n.t('dashboard.series.revenue'),
        config: {
          type: 'line',
          data: {
            labels: d.revenue.map((p) => p.month),
            datasets: [{ label: this.i18n.t('dashboard.series.revenue'), data: d.revenue.map((p) => p.fatturato), borderColor: '#2563eb', backgroundColor: '#2563eb33', fill: true, tension: 0.3 }]
          },
          options: CHART_OPTIONS
        }
      },
      {
        title: this.i18n.t('dashboard.chart.pipeline'),
        config: {
          type: 'doughnut',
          data: {
            labels: d.pipeline.map((p) => p.name),
            datasets: [{ data: d.pipeline.map((p) => p.value), backgroundColor: ['#2563eb', '#10b981', '#f59e0b', '#ef4444', '#8b5cf6', '#06b6d4'] }]
          },
          options: CHART_OPTIONS
        }
      },
      {
        title: this.i18n.t('dashboard.chart.activity'),
        config: {
          type: 'bar',
          data: {
            labels: d.activity.map((p) => p.month),
            datasets: [
              { label: this.i18n.t('dashboard.series.activity'), data: d.activity.map((p) => p['attività']), backgroundColor: '#2563eb' },
              { label: this.i18n.t('dashboard.series.completed'), data: d.activity.map((p) => p.completate), backgroundColor: '#10b981' }
            ]
          },
          options: CHART_OPTIONS
        }
      }
    ];
  });
}
