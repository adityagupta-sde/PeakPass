import { Component, input } from '@angular/core';

@Component({
  selector: 'app-logo',
  standalone: true,
  template: `
    <span class="logo-lockup" [class.compact]="compact()">
      <img src="/favicon.svg" alt="" aria-hidden="true" class="logo-mark" />
      <span class="wordmark">
        <span class="wordmark-peak">Peak</span><span class="wordmark-pass">Pass</span>
      </span>
    </span>
  `,
  styles: [`
    .logo-lockup {
      display: inline-flex;
      align-items: center;
      gap: 0.62rem;
      user-select: none;
    }
    .logo-mark {
      width: 34px;
      height: 34px;
      flex-shrink: 0;
      display: block;
    }
    .compact .logo-mark {
      width: 28px;
      height: 28px;
    }
    .wordmark {
      font-family: var(--font-heading);
      font-size: 1.32rem;
      font-weight: 800;
      letter-spacing: -0.03em;
      line-height: 1;
    }
    .compact .wordmark {
      font-size: 1.15rem;
    }
    .wordmark-peak {
      color: var(--text);
    }
    .wordmark-pass {
      color: var(--accent);
    }
  `]
})
export class LogoComponent {
  readonly compact = input(false);
}
