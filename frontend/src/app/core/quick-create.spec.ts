import { ObjectType } from '../models/object-type';
import { QUICK_CREATE, QUICK_FORMS, QuickCreateContext } from './quick-create';

describe('quick create', () => {
  const context = (keys: string[], opened: string[] = []): QuickCreateContext => ({
    type: (key) => (keys.includes(key) ? ({ key } as ObjectType) : null),
    openForm: (key) => opened.push(key)
  });
  const offered = (keys: string[]) => QUICK_CREATE.filter((e) => e.when(context(keys))).map((e) => e.id);

  it('offers the things created every day, in order', () => {
    expect(offered(['company', 'contact', 'quote', 'invoice', 'task', 'calendar_event', 'lead'])).toEqual(['customer', 'contact', 'quote', 'invoice', 'task', 'calendar_event']);
  });

  it('leaves out the types that are off or read only', () => {
    expect(offered(['task'])).toEqual(['task']);
    expect(offered(['company'])).toEqual(['customer']);
    expect(offered([])).toEqual([]);
  });

  it('opens a form that exists', () => {
    const opened: string[] = [];
    const ctx = context(['company', 'contact', 'quote', 'invoice', 'task', 'calendar_event'], opened);
    QUICK_CREATE.forEach((e) => e.open(ctx));
    expect(opened.filter((id) => id !== 'customer' && !QUICK_FORMS[id])).toEqual([]);
  });
});
