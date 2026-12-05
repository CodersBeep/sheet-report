import { Component } from '@angular/core';
import { RouterLink } from '@angular/router';

@Component({
  selector: 'app-site-footer',
  standalone: true,
  imports: [RouterLink],
  template: `
    <footer>
      <span>© {{ year }} SheetReport</span>
      <nav aria-label="Legal"><a routerLink="/terms">Terms</a><a routerLink="/privacy">Privacy</a></nav>
    </footer>`,
  styles: `
    footer { display: flex; justify-content: space-between; gap: 1rem; flex-wrap: wrap; border-top: 1px solid var(--border); padding: 1.25rem 0 .5rem; color: var(--text-2); font-size: .85rem; }
    nav { display: flex; gap: 1.25rem; } a { color: inherit; text-decoration: none; &:hover { color: var(--text); text-decoration: underline; } }`
})
export class SiteFooterComponent {
  readonly year = new Date().getFullYear();
}
