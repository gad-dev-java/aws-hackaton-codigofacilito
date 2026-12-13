import { DOCUMENT } from '@angular/common';
import { inject, Injectable } from '@angular/core';

@Injectable({ providedIn: 'root' })
export class FocusService {
  private readonly document = inject(DOCUMENT);
  private request = 0;
  heading(): void { this.selector('h1'); }
  selector(selector: string): void {
    const request = ++this.request;
    const previous = this.document.activeElement;
    requestAnimationFrame(() => {
      if (request !== this.request) return;
      const active = this.document.activeElement;
      if (active !== previous && active !== this.document.body && active !== this.document.documentElement) return;
      this.document.querySelector<HTMLElement>(selector)?.focus();
    });
  }
}
