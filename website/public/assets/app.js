const menuToggle = document.querySelector('.menu-toggle');
const navigation = document.querySelector('#main-nav');

function closeMenu() {
  menuToggle?.setAttribute('aria-expanded', 'false');
  navigation?.classList.remove('is-open');
}

menuToggle?.addEventListener('click', () => {
  const open = menuToggle.getAttribute('aria-expanded') !== 'true';
  menuToggle.setAttribute('aria-expanded', String(open));
  navigation?.classList.toggle('is-open', open);
});
navigation?.addEventListener('click', (event) => {
  if (event.target.closest('a')) closeMenu();
});
document.addEventListener('keydown', (event) => {
  if (event.key === 'Escape' && menuToggle?.getAttribute('aria-expanded') === 'true') {
    closeMenu();
    menuToggle.focus();
  }
});

const installTabs = document.querySelector('.install-tabs');
if (installTabs) {
  const tabs = [...installTabs.querySelectorAll('[role="tab"]')];
  const panels = tabs.map((tab) => document.getElementById(tab.getAttribute('aria-controls')));
  function selectInstallTab(index, focus = false) {
    tabs.forEach((tab, i) => {
      tab.setAttribute('aria-selected', String(i === index));
      tab.tabIndex = i === index ? 0 : -1;
      panels[i].hidden = i !== index;
    });
    if (focus) tabs[index].focus();
  }
  function selectInstallHash() {
    const index = panels.findIndex((panel) => `#${panel.id}` === location.hash);
    if (index !== -1) selectInstallTab(index);
  }
  panels.forEach((panel, i) => {
    panel.setAttribute('role', 'tabpanel');
    panel.setAttribute('aria-labelledby', tabs[i].id);
    panel.tabIndex = 0;
  });
  tabs.forEach((tab, index) => {
    tab.addEventListener('click', () => {
      selectInstallTab(index);
      history.replaceState(null, '', `#${panels[index].id}`);
    });
    tab.addEventListener('keydown', (event) => {
      let next;
      if (event.key === 'ArrowRight') next = (index + 1) % tabs.length;
      if (event.key === 'ArrowLeft') next = (index + tabs.length - 1) % tabs.length;
      if (event.key === 'Home') next = 0;
      if (event.key === 'End') next = tabs.length - 1;
      if (next === undefined) return;
      event.preventDefault();
      selectInstallTab(next, true);
      history.replaceState(null, '', `#${panels[next].id}`);
    });
  });
  window.addEventListener('hashchange', selectInstallHash);
  selectInstallTab(0);
  selectInstallHash();
  installTabs.hidden = false;
}

const hero = document.querySelector('.home-preview');
if (hero) {
  const slides = [...hero.querySelectorAll('[data-hero-slide]')];
  const selectors = [...hero.querySelectorAll('[data-hero-select]')];
  const details = [...hero.querySelectorAll('[data-hero-detail]')];
  const track = hero.querySelector('[data-hero-track]');
  const status = hero.querySelector('.hero-status');
  let current = 0;
  function updateSlide(index, announce = false) {
    current = index;
    slides.forEach((slide, i) => {
      slide.toggleAttribute('data-active', i === current);
      slide.inert = i !== current;
      slide.setAttribute('aria-hidden', String(i !== current));
    });
    selectors.forEach((button, i) => button.setAttribute('aria-pressed', String(i === current)));
    details.forEach((detail, i) => { detail.hidden = i !== current; });
    if (announce) status.textContent = slides[current].getAttribute('aria-label');
  }
  selectors.forEach((button, index) => button.addEventListener('click', () => {
    track.scrollTo({ left: index * track.clientWidth, behavior: matchMedia('(prefers-reduced-motion: reduce)').matches ? 'instant' : 'smooth' });
  }));
  track.addEventListener('scroll', () => {
    const index = Math.min(slides.length - 1, Math.max(0, Math.round(track.scrollLeft / track.clientWidth)));
    if (index !== current) updateSlide(index, true);
  });
  new ResizeObserver(() => { track.scrollTo({ left: current * track.clientWidth, behavior: 'instant' }); }).observe(track);
  updateSlide(0);
  hero.querySelector('[data-hero-controls]').hidden = false;
}
if (!matchMedia('(prefers-reduced-motion: reduce)').matches) {
  const clips = new IntersectionObserver((entries) => entries.forEach(({ target, isIntersecting }) => {
    if (isIntersecting) target.play().catch(() => {}); // the browser may refuse: the controls still start it
    else target.pause();
  }), { threshold: 0.4 });
  document.querySelectorAll('.screenshot video').forEach((video) => clips.observe(video));
}
const dialog = document.querySelector('.image-dialog');
document.querySelectorAll('[data-image]').forEach((button) => button.addEventListener('click', () => {
  const image = dialog.querySelector('.dialog-image');
  image.src = button.dataset.image;
  image.alt = button.querySelector('img').alt;
  dialog.querySelector('.dialog-caption').textContent = button.dataset.caption;
  dialog.showModal();
}));
dialog?.querySelector('.dialog-close').addEventListener('click', () => dialog.close());
dialog?.addEventListener('click', (event) => {
  if (event.target === dialog) {
    const bounds = dialog.getBoundingClientRect();
    if (event.clientX < bounds.left || event.clientX > bounds.right || event.clientY < bounds.top || event.clientY > bounds.bottom) dialog.close();
  }
});
