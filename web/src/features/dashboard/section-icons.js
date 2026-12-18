import { html } from 'lit';

const icon = path =>
  html`<span class="title-icon" aria-hidden="true"
    ><svg
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      stroke-width="2.2"
    >
      <path d=${path} /></svg
  ></span>`;

export const TREND_UP_ICON = icon('M4 16l6-6 4 4 6-7');
export const TREND_DOWN_ICON = icon('M4 8l6 6 4-4 6 7');
export const READER_ICON = icon(
  'M12 12a4 4 0 1 0 0-8 4 4 0 0 0 0 8zM4 21c1-4 4-6 8-6s7 2 8 6',
);
