import { signup, sendOtp } from "../api/auth.js";
import { initAuthInteractions } from "../utils/auth-ui.js";

initAuthInteractions();

const form = document.getElementById("signupForm");
const emailInput = document.getElementById('email');
const status = document.getElementById('signupStatus');

form?.addEventListener("submit", async (e) => {
  e.preventDefault();
  const fullName = document.getElementById('fullName').value;
  const email = emailInput.value;
  const otp = document.getElementById('otp').value;
  const submitButton = form.querySelector('button[type="submit"]');
  try {
    status.textContent = 'Creating your account…';
    submitButton.disabled = true;
    const res = await signup({ fullName, email, otp });
    if (res?.jwt) {
      localStorage.setItem('jwt', res.jwt);
      location.href = 'index.html';
    } else {
      status.textContent = 'Account creation could not be completed. Check the code and try again.';
    }
  } catch (e) {
    status.textContent = 'Account creation could not be completed. Check the code and try again.';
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
    status.textContent = 'Requesting an account verification code…';
    await sendOtp({ email, role: 'ROLE_CUSTOMER', purpose: 'CUSTOMER_SIGNUP' });
    status.textContent = 'If the email is eligible, a verification code has been sent.';
  } catch (e) {
    console.error('Send OTP failed:', e);
    status.textContent = 'Could not send a code. Check the email and try again.';
  } finally {
    button.disabled = false;
    button.textContent = 'Send code';
  }
});


