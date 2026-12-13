import { LiveAnnouncer } from '@angular/cdk/a11y';
import { inject, Injectable } from '@angular/core';

@Injectable({ providedIn: 'root' })
export class AnnouncementService {
  private readonly announcer = inject(LiveAnnouncer);
  say(message: string, urgent = false): void {
    void this.announcer.announce(message, urgent ? 'assertive' : 'polite');
  }
}
