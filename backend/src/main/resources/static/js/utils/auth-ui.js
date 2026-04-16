export function initAuthInteractions() {
  document.querySelectorAll('[data-toggle-visibility]').forEach((button) => {
    button.addEventListener('click', () => {
      const input = document.getElementById(button.dataset.toggleVisibility);
      if (!input) return;

      const isVisible = input.type === 'text';
      input.type = isVisible ? 'password' : 'text';
      button.textContent = isVisible ? 'Show code' : 'Hide code';
      button.setAttribute('aria-pressed', String(!isVisible));
    });
  });

  document.querySelectorAll('[data-forgot-password]').forEach((button) => {
    button.addEventListener('click', () => {
      const emailInput = document.getElementById(button.dataset.emailInput);
      const status = document.getElementById(button.dataset.statusTarget);
      if (status) status.textContent = 'Ashion uses email one-time codes instead of passwords. Enter your email and choose “Send code” to sign in.';
      emailInput?.focus();
    });
  });

  document.querySelectorAll('[data-google-signin]').forEach((button) => {
    button.addEventListener('click', () => {
      const status = document.getElementById(button.getAttribute('aria-describedby'))
        || button.closest('[data-auth-card]')?.querySelector('[data-google-status]');
      const accountType = button.dataset.googleSignin === 'seller' ? 'Seller' : 'Customer';
      if (status) {
        status.hidden = false;
        status.textContent = `${accountType} Google sign-in is not configured yet. Use the existing email code flow until a secure backend integration is available.`;
      }
    });
  });
}