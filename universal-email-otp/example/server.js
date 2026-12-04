require("dotenv").config();
const express = require("express");
const { createEmailOtp } = require("../src");

async function main() {
  const app = express();
  const otp = createEmailOtp({
    // Optional: connect these hooks to your own user database.
    // canRequest: async ({ email, purpose }) => {
    //   if (purpose === "signup") return !(await users.findByEmail(email));
    //   return Boolean(await users.findByEmail(email));
    // }
  });
  await otp.connect();
  app.get("/health", (_req, res) => res.json({ ok: true }));
  app.use("/api/email-otp", otp.router);

  // Example protected completion endpoint. Replace this with your actual
  // user creation/session logic. Never treat "verified": true from a client
  // as proof; validate the signed token on the server.
  app.post("/api/auth/example-complete", express.json(), (req, res) => {
    try {
      const verified = otp.verifyToken(req.body?.verificationToken, "signup");
      // Create the user in your DB here, using verified.email.
      // Then issue your normal app session/JWT here.
      return res.json({
        verified: true,
        email: verified.email,
        note: "Demo only: add your real user creation/session logic here."
      });
    } catch {
      return res.status(401).json({ error: "Verification token is invalid or expired." });
    }
  });

  const server = app.listen(Number(process.env.PORT || 4000), () => {
    console.log(`Email OTP example listening on http://localhost:${process.env.PORT || 4000}`);
  });
  const shutdown = async () => {
    server.close();
    await otp.close();
    process.exit(0);
  };
  process.on("SIGINT", shutdown);
  process.on("SIGTERM", shutdown);
}
main().catch(err => { console.error(err); process.exit(1); });