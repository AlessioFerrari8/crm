import { provideHttpClient } from '@angular/common/http';
import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { FormControl, ReactiveFormsModule } from '@angular/forms';

import { DecimalInput } from './decimal';

@Component({ imports: [ReactiveFormsModule, DecimalInput], template: '<input appDecimal [formControl]="c" />' })
class Host {
  readonly c = new FormControl<unknown>(1.5);
}

describe('input[appDecimal]', () => {
  it('reads comma and dot, whatever the language of the browser', () => {
    TestBed.configureTestingModule({ imports: [Host], providers: [provideHttpClient()] });
    const f = TestBed.createComponent(Host);
    f.detectChanges();
    const input = f.nativeElement.querySelector('input') as HTMLInputElement;
    const write = (text: string) => {
      input.value = text;
      input.dispatchEvent(new Event('input'));
      return f.componentInstance.c.value;
    };
    expect(input.type).toBe('text');
    expect(input.value).toBe('1,5');
    expect(write('1,789')).toBe(1.789);
    expect(write('1234,50')).toBe(1234.5);
    expect(write('1.234,50')).toBe(1234.5);
    expect(write('12.5')).toBe(12.5);
    expect(write('')).toBeNull();
    expect(f.componentInstance.c.valid).toBe(true);
    write('12 pezzi');
    expect(f.componentInstance.c.valid).toBe(false);
  });
});
