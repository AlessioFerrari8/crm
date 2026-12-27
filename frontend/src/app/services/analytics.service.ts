import { HttpClient } from '@angular/common/http';
import { Injectable, Service, inject } from '@angular/core';
import { Observable } from 'rxjs';

import { API_BASE_URL } from '../core/api-config';
import { IRevenuePoint } from '../models/IRevenuePoint';
import { IPipelinePoint } from '../models/IPipelinePoint';
import { IActivityPoint } from '../models/IActivityPoint';

@Service()
export class AnalyticsService {
  // http client + url base
  private readonly http = inject(HttpClient);
  private readonly base = `${API_BASE_URL}/api/analytics`;

  // le serie dei grafici
  revenue(): Observable<IRevenuePoint[]> {
    return this.http.get<IRevenuePoint[]>(`${this.base}/revenue`);
  }

  pipeline(): Observable<IPipelinePoint[]> {
    return this.http.get<IPipelinePoint[]>(`${this.base}/pipeline`);
  }

  activity(): Observable<IActivityPoint[]> {
    return this.http.get<IActivityPoint[]>(`${this.base}/activity`);
  }
}
