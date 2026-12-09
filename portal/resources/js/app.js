// Based on the Laravel application skeleton (MIT, Copyright (c) Taylor Otwell).
// Modified 2026 by Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net; changes under Apache-2.0
// SPDX-License-Identifier: Apache-2.0 AND MIT
// Theme toggle + mobile drawer (plain JS, no dependencies).

// Theme: light / dark, saved in localStorage. Falls back to the system preference.
function bindThemeToggle(id) {
    const btn = document.getElementById(id);
    if (!btn) return;
    btn.addEventListener('click', () => {
        try {
            const dark = document.documentElement.classList.toggle('dark');
            localStorage.setItem('theme', dark ? 'dark' : 'light');
        } catch (e) {
            document.documentElement.classList.toggle('dark');
        }
    });
}

// Mobile drawer: hamburger opens, backdrop / close button / Escape / link click closes.
function initDrawer() {
    const drawer = document.getElementById('mobile-drawer');
    const toggle = document.getElementById('menu-toggle');
    if (!drawer || !toggle) return;
    const backdrop = drawer.querySelector('#drawer-backdrop');
    const panel = drawer.querySelector('#drawer-panel');
    const closeBtn = drawer.querySelector('#menu-close');

    const open = () => {
        drawer.hidden = false;
        toggle.setAttribute('aria-expanded', 'true');
        requestAnimationFrame(() => panel.classList.remove('-translate-x-full'));
        document.body.style.overflow = 'hidden';
    };
    const close = () => {
        panel.classList.add('-translate-x-full');
        toggle.setAttribute('aria-expanded', 'false');
        document.body.style.overflow = '';
        setTimeout(() => { drawer.hidden = true; }, 200);
    };

    toggle.addEventListener('click', open);
    backdrop?.addEventListener('click', close);
    closeBtn?.addEventListener('click', close);
    drawer.querySelectorAll('[data-menu-link]').forEach((a) => a.addEventListener('click', close));
    document.addEventListener('keydown', (e) => {
        if (e.key === 'Escape' && !drawer.hidden) close();
    });
}

bindThemeToggle('theme-toggle');
bindThemeToggle('theme-toggle-mobile');
initDrawer();
