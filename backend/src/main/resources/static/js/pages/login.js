import { login, sendOtp } from "../api/auth.js";
import { initAuthInteractions } from "../utils/auth-ui.js";

initAuthInteractions();

const form = document.getElementById("loginForm");
const emailInput = document.getElementById('email');
const status = document.getElementById('loginStatus');

form?.addEventListener("submit", async (e) => {
  e.preventDefault();
  const email = emailInput.value;
  const otp = document.getElementById('otp').value;
  const submitButton = form.querySelector('button[type="submit"]');
  try {
    status.textContent = 'Signing in…';
    submitButton.disabled = true;
    const res = await login({ email, otp });
    if (res?.jwt) {
      localStorage.setItem('jwt', res.jwt);
      try {
        const role = res?.role || 'ROLE_CUSTOMER';
        if (role === 'ROLE_ADMIN') {
          localStorage.setItem('jwt_admin', res.jwt);
          alert('Admin login successful');
          location.href = 'admin-dashboard.html';
          return;
        }
        localStorage.setItem('jwt_user', res.jwt);
      } catch(_) {}
      alert('Login successful');
      const params = new URLSearchParams(location.search);
      const next = params.get('next');
      location.href = next || 'index.html';
    } else {
      status.textContent = 'Login could not be completed. Check the code and try again.';
    }
  } catch (e) {
    status.textContent = 'Login could not be completed. Check the code and try again.';
    console.error(e);
  } finally {
    submitButton.disabled = false;
  }
});

document.getElementById('sendOtp')?.addEventListener('click', async () => {
  const email = emailInput.value;
  if (!emailInput.reportValidity()) return;
  const button = document.getElementById('sendOtp');
  try {
    button.disabled = true;
    button.textContent = 'Sending…';
    status.textContent = 'Requesting a sign-in code…';
    await sendOtp({ email, role: 'ROLE_CUSTOMER', purpose: 'CUSTOMER_LOGIN' });
    status.textContent = 'If the account is eligible, a sign-in code has been sent.';
  } catch (e) {
    status.textContent = 'Could not send a code. Check the email and try again.';
    console.error(e);
  } finally {
    button.disabled = false;
    button.textContent = 'Send code';
  }
});


