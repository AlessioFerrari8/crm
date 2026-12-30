import { RecordContext } from '../../core/record-context';
import { canFollow } from './composer-tabs';

function open(objectKey: string, relations: string[] = [], tasks = true): RecordContext {
  const fields = relations.map((key) => ({ key, type: 'RELATION' }));
  return { objectKey: () => objectKey, type: () => ({ fields }), moduleOn: () => tasks, canWrite: () => true } as unknown as RecordContext;
}

describe('the next step of a record', () => {
  it('is planned for a customer and for what has one', () => {
    expect(canFollow(open('contact'))).toBe(true);
    expect(canFollow(open('lead', ['company']))).toBe(true);
    expect(canFollow(open('ticket', ['company', 'contact']))).toBe(true);
    expect(canFollow(open('contact', [], false))).toBe(false);
  });

  it('is not asked on a product, nor on what is already a step', () => {
    expect(canFollow(open('product', ['category']))).toBe(false);
    for (const step of ['task', 'calendar_event', 'reminder']) expect(canFollow(open(step, ['company', 'contact']))).toBe(false);
  });
});
