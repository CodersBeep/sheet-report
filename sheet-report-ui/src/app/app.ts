import { Component } from '@angular/core';
import { inject } from '@angular/core';
import { AuthService } from './core/auth/auth.service';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';

@Component({
  selector: 'app-root',
  imports: [RouterOutlet, RouterLink, RouterLinkActive],
  templateUrl: './app.html',
  styleUrl: './app.scss'
})
export class App {
  protected readonly auth = inject(AuthService);
  protected readonly steps = [
    { path: '/upload', label: 'Upload' },
    { path: '/mapping', label: 'Map columns' },
    { path: '/builder', label: 'Build' },
    { path: '/preview', label: 'Preview' }
  ];
}
