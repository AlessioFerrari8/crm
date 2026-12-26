import { Routes } from '@angular/router';

// le due rotte generiche restano le ultime: prendono qualunque /o/...
export const recordsRoutes: Routes = [
  {
    path: 'search',
    title: 'route.search',
    loadComponent: () => import('../../pages/search/search').then((m) => m.Search)
  },
  {
    path: 'duplicates',
    title: 'route.duplicates',
    loadComponent: () => import('../../pages/duplicates/duplicates').then((m) => m.Duplicates)
  },
  {
    path: 'tags/:tagId',
    title: 'route.tags',
    loadComponent: () => import('../../pages/tag-records/tag-records').then((m) => m.TagRecords)
  },
  {
    path: 'o/:objectKey',
    loadComponent: () => import('../../pages/record-list/record-list').then((m) => m.RecordList)
  },
  {
    path: 'o/:objectKey/:id',
    loadComponent: () => import('../../pages/record-detail/record-detail').then((m) => m.RecordDetail)
  }
];
