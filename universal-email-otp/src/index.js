const crypto = require("node:crypto");
const express = require("express");
const jwt = require("jsonwebtoken");
const defaultConfig = require("./config");
const { createEmailSender } = require("./email");
const { createStore } = require("./store");

const PURPOSES = new Set(["signup", "signin"]);
const normalizeEmail = email => String(email || "").trim().toLowerCase();
const otpKey = (email, purpose) => `${purpose}:${email}`;
const hashCode = (code, secret) =>
  crypto.createHmac("sha256", secret).update(String(code)).digest("hex");
const safeEqual = (a, b) => {
  const aa = Buffer.from(String(a));
  const bb = Buffer.from(String(b));
  return aa.length === bb.length && crypto.timingSafeEqual(aa, bb);
};
const validEmail = email => /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email);

function createEmailOtp(options = {}) {
  const config = { ...defaultConfig, ...options.config };
  if (!config.jwtSecret || config.jwtSecret.length < 32) {
    throw new Error("OTP_JWT_SECRET must be set to a random secret of at least 32 characters.");
  }
  const store = options.store || createStore(config);
  const emailSender = options.emailSender || createEmailSender(config);
  const router = express.Router();
  router.use(express.json({ limit: "10kb" }));
  router.use((req, res, next) => {
    res.setHeader("Cache-Control", "no-store");
    next();
});

  // Optional host-app policy hooks. Return false to reject a request without exposing account details.
  const canRequest = options.canRequest || (async () => true);
  const beforeSend = options.beforeSend || (async () => true);

  router.post("/request", async (req, res) => {
    try {
      const email = normalizeEmail(req.body?.email);
      const purpose = String(req.body?.purpose || "").toLowerCase();
      if (!validEmail(email) || !PURPOSES.has(purpose)) {
        return res.status(400).json({ error: "Enter a valid email and purpose ('signup' or 'signin')." });
      }
      if (!(await canRequest({ email, purpose, req }))) {
        // Generic response helps avoid account enumeration.
        return res.json({ message: "If this email can use this action, a code will be sent." });
      }
      const now = Date.now();
      const key = otpKey(email, purpose);
      const existing = await store.get(key);
      if (existing && existing.resendAfter > now) {
        return res.status(429).json({
          error: "Please wait before requesting another code.",
          retryAfterSeconds: Math.ceil((existing.resendAfter - now) / 1000)
        });
      }
      const count = await store.countRequests(key, now - 3600000);
      if (count >= config.requestLimitPerHour) {
        return res.status(429).json({ error: "Too many code requests. Try again later." });
      }
      if (!(await beforeSend({ email, purpose, req }))) {
        return res.json({ message: "If this email can use this action, a code will be sent." });
      }

      const code = crypto.randomInt(0, 10 ** config.otpLength).toString().padStart(config.otpLength, "0");
      const expiresAt = now + config.otpTtlSeconds * 1000;
      await store.put(key, {
        codeHash: hashCode(code, config.jwtSecret),
        expiresAt: new Date(expiresAt),
        resendAfter: now + config.resendCooldownSeconds * 1000,
        attempts: 0,
        createdAt: new Date(now)
      });
      await store.addRequest(key, now);
      try {
        await emailSender.sendOtp({
          email, code, purpose,
          expiresInMinutes: Math.max(1, Math.ceil(config.otpTtlSeconds / 60))
        });
      } catch (err) {
        await store.delete(key);
        throw err;
      }
      return res.status(200).json({
        message: "If this email can use this action, a verification code has been sent.",
        expiresInSeconds: config.otpTtlSeconds,
        resendAfterSeconds: config.resendCooldownSeconds
      });
    } catch (err) {
      console.error("[email-otp] request failed:", err.message);
      return res.status(err.code === "SMTP_NOT_CONFIGURED" ? 503 : 500).json({
        error: err.code === "SMTP_NOT_CONFIGURED" ? "Email delivery is not configured." : "Could not send a verification code."
      });
    }
  });

  router.post("/verify", async (req, res) => {
    try {
      const email = normalizeEmail(req.body?.email);
      const purpose = String(req.body?.purpose || "").toLowerCase();
      const code = String(req.body?.code || "").trim();
      if (!validEmail(email) || !PURPOSES.has(purpose) || !new RegExp(`^\\d{${config.otpLength}}$`).test(code)) {
        return res.status(400).json({ error: "Enter a valid email, purpose, and 6-digit code." });
      }
      const key = otpKey(email, purpose);
      const record = await store.get(key);
      if (!record || new Date(record.expiresAt).getTime() <= Date.now()) {
        await store.delete(key);
        return res.status(400).json({ error: "Code is invalid or expired. Request a new code." });
      }
      if (record.attempts >= config.maxAttempts) {
        await store.delete(key);
        return res.status(429).json({ error: "Too many incorrect attempts. Request a new code." });
      }
      const suppliedHash = hashCode(code, config.jwtSecret);
      if (!safeEqual(suppliedHash, record.codeHash)) {
        record.attempts += 1;
        if (record.attempts >= config.maxAttempts) await store.delete(key);
        else await store.put(key, record);
        return res.status(400).json({
          error: "Code is incorrect.",
          attemptsRemaining: Math.max(0, config.maxAttempts - record.attempts)
        });
      }
      await store.delete(key);
     const verificationToken = jwt.sign(
        {
            email,
            purpose,
            scope: "email_verified"
        },
        config.jwtSecret,
        {
            algorithm: "HS256",

            expiresIn: config.verificationTokenTtlSeconds,

            issuer: "universal-email-otp",

            jwtid: crypto.randomUUID()
        }
       );
      return res.json({
        verified: true,
        email,
        purpose,
        verificationToken,
        expiresInSeconds: config.verificationTokenTtlSeconds,
        message: "Email verified. Use the short-lived token in your app's signup/signin completion step."
      });
    } catch (err) {
      console.error("[email-otp] verify failed:", err.message);
      return res.status(500).json({ error: "Could not verify the code." });
    }
  });

  return {
    router,
    async connect() { await store.connect(); },
    async close() { await store.close(); },
    // Call this from your app's protected signup/signin completion endpoint.
    verifyToken(token, expectedPurpose) {
      const payload = jwt.verify(token, config.jwtSecret, { issuer: "universal-email-otp" });
      if (payload.scope !== "email_verified" || !PURPOSES.has(payload.purpose)) {
        throw new Error("Invalid email verification token.");
      }
      if (expectedPurpose && payload.purpose !== expectedPurpose) {
        throw new Error("Verification token purpose does not match.");
      }
      return { email: payload.email, purpose: payload.purpose };
    }
  };
}

module.exports = { createEmailOtp };