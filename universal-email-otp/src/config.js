const positiveInt = (name, fallback) => {
  const value = Number.parseInt(process.env[name] || String(fallback), 10);
  return Number.isFinite(value) && value > 0 ? value : fallback;
};

module.exports = {
  port: positiveInt("PORT", 4000),
  nodeEnv: process.env.NODE_ENV || "development",
  otpLength: 6,
  otpTtlSeconds: positiveInt("OTP_TTL_SECONDS", 300),
  resendCooldownSeconds: positiveInt("OTP_RESEND_COOLDOWN_SECONDS", 60),
  maxAttempts: positiveInt("OTP_MAX_ATTEMPTS", 5),
  requestLimitPerHour: positiveInt("OTP_REQUEST_LIMIT_PER_HOUR", 10),
  verificationTokenTtlSeconds: positiveInt("VERIFICATION_TOKEN_TTL_SECONDS", 600),
  jwtSecret: process.env.OTP_JWT_SECRET || "",
  mongoUri: process.env.MONGODB_URI || "",
  mongoDatabase: process.env.MONGODB_DATABASE || "universal_otp",
  smtp: {
    host: process.env.SMTP_HOST || "",
    port: positiveInt("SMTP_PORT", 587),
    secure: String(process.env.SMTP_SECURE || "false").toLowerCase() === "true",
    user: process.env.SMTP_USER || "",
    pass: process.env.SMTP_PASS || "",
    from: process.env.MAIL_FROM || process.env.SMTP_USER || ""
  }
};