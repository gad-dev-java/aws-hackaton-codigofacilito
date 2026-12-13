import { DOCUMENT } from '@angular/common';
import { Component, computed, effect, inject, signal } from '@angular/core';
import { Router, RouterLink, RouterOutlet } from '@angular/router';
import { SessionRecovery } from './core/session/session-recovery';

@Component({
  selector: 'app-root',
  imports: [RouterLink, RouterOutlet],
  templateUrl: './app.html',
  styleUrl: './app.css'
})
export class App {
  private readonly document = inject(DOCUMENT);
  readonly textSize=signal(20);
  readonly largeText=computed(()=>this.textSize()>20);
  readonly highContrast = signal(false);
  private readonly recovery=inject(SessionRecovery);
  private readonly router=inject(Router);
  constructor() {
    effect(()=>{
      const error=this.recovery.session.error();
      if(!this.recovery.busy() && this.recovery.terminal(error) && this.recovery.session.credentials.access()) {
        this.recovery.unavailable(error!);void this.router.navigateByUrl('/avance-no-disponible');
      }
    });
  }
  skipToContent(event: Event): void {
    event.preventDefault();
    this.document.getElementById('contenido')?.focus();
  }
  toggleText() {
    this.textSize.update(value=>value===24?20:value+2);
    this.document.documentElement.style.setProperty('--text-size',this.textSize()+'px');
  }
  toggleContrast() {
    this.highContrast.update(value => !value);
    this.document.documentElement.dataset['contrast'] = this.highContrast() ? 'high' : 'normal';
  }
}
