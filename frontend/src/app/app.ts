import { DOCUMENT } from '@angular/common';
import { Component, inject, signal } from '@angular/core';
import { RouterLink, RouterOutlet } from '@angular/router';

@Component({
  selector: 'app-root',
  imports: [RouterLink, RouterOutlet],
  templateUrl: './app.html',
  styleUrl: './app.css'
})
export class App {
  private readonly document = inject(DOCUMENT);
  readonly largeText = signal(false);
  readonly highContrast = signal(false);
  toggleText() {
    this.largeText.update(value => !value);
    this.document.documentElement.style.setProperty('--text-size', this.largeText() ? '24px' : '20px');
  }
  toggleContrast() {
    this.highContrast.update(value => !value);
    this.document.documentElement.dataset['contrast'] = this.highContrast() ? 'high' : 'normal';
  }
}
