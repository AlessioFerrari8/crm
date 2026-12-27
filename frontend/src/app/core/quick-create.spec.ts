import { ObjectType } from '../models/object-type';
import { QUICK_CREATE, QuickCreateContext } from './quick-create';

describe('quick create', () => {
  const context = (keys: string[], opened: string[] = []): QuickCreateContext => ({
    type: (key) => (keys.includes(key) ? ({ key } as ObjectType) : null),
    openForm: (key) => opened.push(key)
  });
  const all = ['lead', 'company', 'ticket', 'calendar_event', 'contact', 'opportunity', 'project', 'task'];

  it('offers what the button offered before, in the same order', () => {
    expect(QUICK_CREATE.filter((e) => e.when(context(all))).map((e) => e.id)).toEqual(all);
  });

  it('leaves out the types that are off or read only, and opens the form of the chosen one', () => {
    const opened: string[] = [];
    const ctx = context(['contact'], opened);
    const offered = QUICK_CREATE.filter((e) => e.when(ctx));
    expect(offered.map((e) => e.id)).toEqual(['contact']);
    offered[0].open(ctx);
    expect(opened).toEqual(['contact']);
  });
});
