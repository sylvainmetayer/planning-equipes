import { describe, expect, it } from 'vitest';
import { telHref } from './tel-href';

describe('telHref', () => {
  it('keeps the digits and a leading plus only', () => {
    expect(telHref('+33 6 12 34 56 78')).toBe('tel:+33612345678');
    expect(telHref('(01) 23.45')).toBe('tel:012345');
    expect(telHref('06 12 +34')).toBe('tel:061234');
  });

  it('gives no link to a number too long to be one', () => {
    expect(telHref('06 12 34 56 78 06 12 34 56 78')).toBeNull();
    expect(telHref('+33 6 12 34 56 78')).not.toBeNull();
  });

  it('gives no link when no digit is left', () => {
    expect(telHref('')).toBeNull();
    expect(telHref('+')).toBeNull();
    expect(telHref('poste (interne)')).toBeNull();
  });
});
