# Universal Email OTP Verification

A reusable Node.js + Express module that sends a six-digit email OTP for **signup** and **signin**. It is designed to be mounted into different apps, rather than hard-wiring user accounts or sessions to one project.

## Features

- Six-digit numeric codes, including codes that start with zero
- Email delivery through SMTP (Gmail App Password, Brevo SMTP, or another SMTP provider)
- OTP expiry (default 5 minutes), resend cooldown, hourly request limit, and limited attempts
- OTPs are stored as HMAC hashes, not plain text
- One-time use: a successful OTP is deleted
- Short-lived signed verification token for the host app to consume server-side
- MongoDB persistence (works with MongoDB Atlas Free M0); in-memory mode only for local development
- Signup/signin purpose separation and generic request response to reduce account enumeration
- No paid OTP vendor is required; SMTP provider limits and terms apply

## Folder structure

```text
universal-email-otp/
├── src/
│   ├── index.js       # OTP API routes, code generation, verification, signed token helper
│   ├── config.js      # Reads environment variables and applies safe defaults
│   ├── email.js       # Sends email using SMTP via Nodemailer
│   └── store.js       # Memory store for local development + MongoDB store for persistence
├── example/
│   └── server.js      # Runnable Express example showing how to mount the module
├── .env.example       # Configuration template; copy to .env
├── .gitignore         # Keeps .env and node_modules out of source control
├── package.json       # Dependencies and npm scripts
└── README.md          # Setup, API usage, integration and security notes
```

## Requirements

- Node.js 18+
- An SMTP account/relay. For Gmail, enable 2-Step Verification and create an **App Password**; do not use your normal Gmail password.
- MongoDB Atlas Free M0 or local MongoDB for persistence. For local-only testing, MongoDB can be omitted.

## Setup

1. Extract the ZIP.
2. Open a terminal in this folder.
3. Install dependencies:

   ```bash
   npm install
   ```

4. Copy `.env.example` to `.env`.
5. Set `OTP_JWT_SECRET` to a random secret of at least 32 characters. For example, generate one locally with:

   ```bash
   node -e "console.log(require('crypto').randomBytes(48).toString('hex'))"
   ```

6. Configure SMTP variables. For Gmail, use an App Password in `SMTP_PASS`.
7. For persistent storage, set `MONGODB_URI` and `MONGODB_DATABASE`. MongoDB Atlas Free M0 is sufficient for a small project. If you omit MongoDB in development, the module uses in-memory storage and pending codes disappear when the process restarts.
8. Start the example:

   ```bash
   npm run start:example
   ```

The example runs at `http://localhost:4000`.

## API

Base path in the example: `/api/email-otp`

### 1. Request a code

`POST /api/email-otp/request`

```json
{
  "email": "person@example.com",
  "purpose": "signup"
}
```

`purpose` must be `signup` or `signin`.

Successful response:

```json
{
  "message": "If this email can use this action, a verification code has been sent.",
  "expiresInSeconds": 300,
  "resendAfterSeconds": 60
}
```

### 2. Verify a code

`POST /api/email-otp/verify`

```json
{
  "email": "person@example.com",
  "purpose": "signup",
  "code": "042817"
}
```

Successful response includes a short-lived `verificationToken`:

```json
{
  "verified": true,
  "email": "person@example.com",
  "purpose": "signup",
  "verificationToken": "<signed-token>",
  "expiresInSeconds": 600
}
```

Keep the token short-lived and send it only to your own backend. **Do not create a user or issue a login session just because the frontend says verification succeeded.** Your backend must validate this token using `otp.verifyToken(token, "signup")` or `otp.verifyToken(token, "signin")`, then perform your app's actual signup/signin logic. For signup, create the account only after verification. For signin, confirm the account exists and then issue your normal session/cookie/JWT. The OTP module intentionally does not invent your user schema or session strategy.

### 3. Consume the verification token in your own backend

```js
const verified = otp.verifyToken(req.body.verificationToken, "signup");
// verified.email is now server-verified.
// Create the user and issue your app's session here.
```

The helper validates signature, expiry, issuer, scope, and optional purpose. A verification token is a short-lived bearer credential: do not log it or expose it in URLs. For stronger one-time completion semantics, add a `jti` store and mark each token as consumed in your app.

## Mount in an existing Express app

```js
const { createEmailOtp } = require("./path/to/universal-email-otp/src");

const otp = createEmailOtp();
await otp.connect();
app.use("/api/email-otp", otp.router);

// On shutdown:
await otp.close();
```

Make sure your host app's JSON middleware is configured. Avoid mounting this router behind a public proxy that bypasses your normal rate limiting. Add IP-based throttling at the edge (for example, a free-tier compatible rate-limiting middleware), HTTPS in production, monitoring, and abuse alerts.

## Optional policy hooks

You can restrict signup to new email addresses and signin to existing users by passing your own user lookup logic:

```js
const otp = createEmailOtp({
  canRequest: async ({ email, purpose }) => {
    const user = await users.findByEmail(email); // your DB adapter
    if (purpose === "signup") return !user;
    return Boolean(user);
  }
});
```

Be mindful that returning different responses or timing for existing vs. missing accounts can reveal account existence. For public-facing applications, consider always returning the same message and applying policy carefully.

## Email provider notes

- **Gmail SMTP:** no charge for ordinary personal use, but sending limits and anti-abuse rules apply. Use an App Password, not your Gmail login password.
- **Brevo or another SMTP provider:** check the current free-tier quota and terms before relying on it.
- This module does not require Twilio or a paid SMS OTP service.

## Security checklist before production

- [ ] Set a strong random `OTP_JWT_SECRET` and keep `.env` out of Git.
- [ ] Use HTTPS only.
- [ ] Use MongoDB or another durable store; do not use in-memory storage in production.
- [ ] Add IP-based rate limiting/WAF and monitor email sending.
- [ ] Set SPF, DKIM, and DMARC for a custom sender domain where possible.
- [ ] Validate account existence and state in your own app before creating a session.
- [ ] Use secure, HttpOnly, SameSite cookies for browser sessions where appropriate.
- [ ] Do not log OTP codes, verification tokens, or SMTP credentials.
- [ ] Consider CAPTCHA after repeated requests and alert on unusual volume.
- [ ] Test expired, incorrect, reused, and over-attempt OTPs.

## Important scope note

This is a reusable **email verification component**, not a complete identity provider. It verifies control of an email address and issues a short-lived signed token. Each project still needs its own user database logic, signup fields, session management, authorization, password/social login policy, and account recovery rules.
