import { unsafeCSS } from 'lit';
import arrowDown from '../assets/arrow_down.svg';
import search from '../assets/search.svg';

// A url() written inside a Lit css`` block is never seen by Vite, so the file is left out of the build.
// Double quotes: Vite inlines small SVGs as data URLs that contain single quotes.
export const arrowDownIcon = unsafeCSS(`url("${arrowDown}")`);
export const searchIcon = unsafeCSS(`url("${search}")`);
