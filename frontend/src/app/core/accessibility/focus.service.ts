import { DOCUMENT } from '@angular/common';
import { inject, Injectable } from '@angular/core';

@Injectable({ providedIn: 'root' })
export class FocusService {
  private readonly document = inject(DOCUMENT);
  heading(): void { this.selector('h1'); }
  selector(selector: string): void {
    requestAnimationFrame(() => this.document.querySelector<HTMLElement>(selector)?.focus());
  }
}
