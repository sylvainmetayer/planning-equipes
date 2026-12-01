import { TestBed } from '@angular/core/testing';
import { describe, expect, it } from 'vitest';
import { PageFocusService } from './page-focus.service';

describe('PageFocusService', () => {
  function main(): HTMLElement {
    const element = document.createElement('main');
    element.tabIndex = -1;
    document.body.append(element);
    return element;
  }

  it('moves the focus on arrival without asking for the ring', () => {
    const element = main();
    TestBed.inject(PageFocusService).arriveOn(element);
    expect(document.activeElement).toBe(element);
    expect(element.classList.contains('skip-focused')).toBe(false);
    element.remove();
  });

  it('asks for the ring through the skip link only, and drops it on blur', () => {
    const element = main();
    TestBed.inject(PageFocusService).skipTo(new Event('click'), element);
    expect(document.activeElement).toBe(element);
    expect(element.classList.contains('skip-focused')).toBe(true);
    element.blur();
    expect(element.classList.contains('skip-focused')).toBe(false);
    element.remove();
  });
});
