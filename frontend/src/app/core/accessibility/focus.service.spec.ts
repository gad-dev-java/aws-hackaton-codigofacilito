import { TestBed } from '@angular/core/testing';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { FocusService } from './focus.service';

let frames: FrameRequestCallback[];
beforeEach(() => {
  TestBed.configureTestingModule({});
  frames = [];
  vi.stubGlobal('requestAnimationFrame', (callback: FrameRequestCallback) => frames.push(callback));
  document.body.innerHTML = '<h1 tabindex="-1">Pregunta</h1><input id="answer"><button id="edit">Editar</button>';
});
afterEach(() => { document.body.innerHTML = ''; vi.unstubAllGlobals(); });

it('does not steal focus after the person starts editing before the next frame', () => {
  const service = TestBed.inject(FocusService);
  service.heading();
  const input = document.querySelector<HTMLInputElement>('#answer')!;
  input.focus(); input.value = 'François Demo';
  frames[0](0);
  expect(document.activeElement).toBe(input);
  expect(input.value).toBe('François Demo');
});

it('focuses the heading after the previous route control is removed', () => {
  const previous = document.querySelector<HTMLElement>('#edit')!;
  previous.focus();
  TestBed.inject(FocusService).heading();
  previous.remove();
  frames[0](0);
  expect(document.activeElement).toBe(document.querySelector('h1'));
});

it('ignores a superseded focus request', () => {
  const service = TestBed.inject(FocusService);
  service.heading(); service.selector('#edit');
  frames[0](0);
  expect(document.activeElement).toBe(document.body);
  frames[1](0);
  expect(document.activeElement).toBe(document.querySelector('#edit'));
});
