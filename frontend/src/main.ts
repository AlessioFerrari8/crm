import { bootstrapApplication } from '@angular/platform-browser';
import { appConfig } from './app/app.config';
import { App } from './app/app';
import { registerLocaleData } from '@angular/common';
import localeIt from '@angular/common/locales/it';
import localeEnGb from '@angular/common/locales/en-GB';

bootstrapApplication(App, appConfig)
  .catch((err) => console.error(err));

// serve alle pipe number/date quando passo i18n.lang() come locale ('en' è già incluso in Angular)
registerLocaleData(localeIt, 'it-IT');
registerLocaleData(localeEnGb);
