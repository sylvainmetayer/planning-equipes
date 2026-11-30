import { provideZonelessChangeDetection } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { NotificationService } from '../core/notification.service';
import { OutputPanel } from './output-panel';

describe('OutputPanel', () => {
  let fixture: ComponentFixture<OutputPanel>;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        { provide: NotificationService, useValue: { notify: vi.fn() } },
      ],
    });
    fixture = TestBed.createComponent(OutputPanel);
  });

  it('renders nothing while the text is empty', async () => {
    await fixture.whenStable();
    expect(fixture.nativeElement.querySelector('.output-panel')).toBeNull();
  });

  it('reads one outcome as a sentence, in prose, with no technical frame', async () => {
    fixture.componentRef.setInput('text', 'Calcul planifié : il démarrera de lui-même.');
    await fixture.whenStable();

    const phrase = fixture.nativeElement.querySelector('.output-panel-phrase') as HTMLElement;
    expect(phrase.textContent).toBe('Calcul planifié : il démarrera de lui-même.');
    expect(fixture.nativeElement.querySelector('pre')).toBeNull();
    expect(fixture.nativeElement.querySelector('details')).toBeNull();
  });

  it('folds what follows the sentence under « Détail »', async () => {
    fixture.componentRef.setInput(
      'text',
      'Import refusé : 2 lignes en erreur.\nligne 3 : code inconnu\nligne 9 : date',
    );
    await fixture.whenStable();

    expect(fixture.nativeElement.querySelector('.output-panel-phrase').textContent).toBe(
      'Import refusé : 2 lignes en erreur.',
    );
    const details = fixture.nativeElement.querySelector('details') as HTMLDetailsElement;
    expect(details.open).toBe(false);
    expect(details.querySelector('summary')!.textContent).toBe('Détail');
    expect(details.querySelector('pre')!.textContent).toBe(
      'ligne 3 : code inconnu\nligne 9 : date',
    );
  });

  it('keeps a journal whole and monospaced when the page asks for one', async () => {
    fixture.componentRef.setInput('journal', true);
    fixture.componentRef.setInput('text', '{\n  "score": "0hard"\n}');
    await fixture.whenStable();

    const pre = fixture.nativeElement.querySelector('pre') as HTMLElement;
    expect(pre.textContent).toContain('"score": "0hard"');
    expect(pre.getAttribute('role')).toBe('log');
    expect(fixture.nativeElement.querySelector('.output-panel-phrase')).toBeNull();
  });

  it('hides the panel again when the text is cleared', async () => {
    fixture.componentRef.setInput('text', 'something');
    await fixture.whenStable();
    expect(fixture.nativeElement.querySelector('.output-panel')).not.toBeNull();

    fixture.componentRef.setInput('text', '');
    await fixture.whenStable();
    expect(fixture.nativeElement.querySelector('.output-panel')).toBeNull();
  });

  it('announces its output instead of writing into silence', async () => {
    fixture.componentRef.setInput('text', '3 erreurs de validation');
    await fixture.whenStable();

    const phrase = fixture.nativeElement.querySelector('.output-panel-phrase') as HTMLElement;
    expect(phrase.getAttribute('role')).toBe('status');
  });

  it('copies the text and says so on the button, or reports a refused clipboard', async () => {
    const writeText = vi.fn(() => Promise.resolve());
    Object.defineProperty(navigator, 'clipboard', { configurable: true, value: { writeText } });
    fixture.componentRef.setInput('text', 'Résolution terminée.\nScore 0hard');
    await fixture.whenStable();

    (fixture.nativeElement.querySelector('button') as HTMLButtonElement).click();
    await vi.waitFor(() =>
      expect(writeText).toHaveBeenCalledWith('Résolution terminée.\nScore 0hard'),
    );
    await fixture.whenStable();
    expect(fixture.nativeElement.querySelector('button').textContent).toContain('Copié');

    writeText.mockRejectedValueOnce(new Error('denied'));
    const notify = TestBed.inject(NotificationService).notify as ReturnType<typeof vi.fn>;
    (fixture.nativeElement.querySelector('button') as HTMLButtonElement).click();
    await vi.waitFor(() => expect(notify).toHaveBeenCalledOnce());
    expect(notify.mock.calls[0][0].variant).toBe('error');
  });
});
