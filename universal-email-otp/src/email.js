const nodemailer = require("nodemailer");

function createEmailSender(config) {
  const ready = Boolean(config.smtp.host && config.smtp.user && config.smtp.pass && config.smtp.from);
  const transporter = ready
    ? nodemailer.createTransport({
        host: config.smtp.host,
        port: config.smtp.port,
        secure: config.smtp.secure,
        auth: { user: config.smtp.user, pass: config.smtp.pass }
      })
    : null;

  return {
    isConfigured: () => Boolean(transporter),
    async sendOtp({ email, code, purpose, expiresInMinutes }) {
      if (!transporter) {
        const error = new Error("SMTP is not configured. Set SMTP_HOST, SMTP_USER, SMTP_PASS, and MAIL_FROM.");
        error.code = "SMTP_NOT_CONFIGURED";
        throw error;
      }
      const action = purpose === "signup" ? "create your account" : "sign in";
      await transporter.sendMail({
        from: config.smtp.from,
        to: email,
        subject: `Your verification code`,
        text: `Your 6-digit code to ${action} is ${code}. It expires in ${expiresInMinutes} minutes. If you did not request this, you can ignore this email.`,
        html: `<div style="font-family:Arial,sans-serif;max-width:520px;margin:auto;padding:24px;color:#172033"><h2>Email verification</h2><p>Use this code to ${action}:</p><div style="font-size:32px;font-weight:700;letter-spacing:8px;padding:16px 0">${code}</div><p>This code expires in ${expiresInMinutes} minutes. Never share it with anyone.</p><p style="color:#667085;font-size:12px">If you did not request this code, you can ignore this email.</p></div>`
      });
    }
  };
}

module.exports = { createEmailSender };