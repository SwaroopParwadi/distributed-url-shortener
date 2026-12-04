const test = require("node:test");
const assert = require("node:assert/strict");
const express = require("express");

const { createEmailOtp } = require("../src");
const {
  MemoryOtpStore,
  MongoOtpStore
} = require("../src/store");

const JWT_SECRET =
  "test-only-otp-secret-that-is-longer-than-32-bytes";

async function startTestService(options = {}) {
  const sentMessages = [];

  const store =
    options.store || new MemoryOtpStore();

  const emailSender =
    options.emailSender || {
      async sendOtp(message) {
        sentMessages.push(message);
      }
    };

  const otp = createEmailOtp({
    store,
    emailSender,

    config: {
      jwtSecret: JWT_SECRET,
      otpLength: 6,
      otpTtlSeconds: 300,
      resendCooldownSeconds: 60,
      maxAttempts: 5,
      requestLimitPerHour: 10,
      verificationTokenTtlSeconds: 600,
      ...options.config
    }
  });

  await otp.connect();

  const app = express();

  app.use(
    "/api/email-otp",
    otp.router
  );

  const server = await new Promise(
    (resolve, reject) => {
      const listener = app.listen(
        0,
        "127.0.0.1",
        () => resolve(listener)
      );

      listener.once(
        "error",
        reject
      );
    }
  );

  const address = server.address();

  const origin =
    `http://127.0.0.1:${address.port}`;

  return {
    otp,
    store,
    sentMessages,

    async post(path, body) {
      const response = await fetch(
        origin + path,
        {
          method: "POST",

          headers: {
            "Content-Type":
              "application/json"
          },

          body: JSON.stringify(body)
        }
      );

      return {
        status: response.status,
        body: await response.json()
      };
    },

    async close() {
      await new Promise(
        (resolve, reject) => {
          server.close(error =>
            error
              ? reject(error)
              : resolve()
          );
        }
      );

      await otp.close();
    }
  };
}

test(
  "requests and verifies an OTP, then prevents code reuse",
  async () => {
    const service =
      await startTestService();

    try {
      const requested =
        await service.post(
          "/api/email-otp/request",
          {
            email:
              " Person@Example.com ",
            purpose: "signup"
          }
        );

      assert.equal(
        requested.status,
        200
      );

      assert.equal(
        service.sentMessages.length,
        1
      );

      assert.equal(
        service.sentMessages[0].email,
        "person@example.com"
      );

      assert.match(
        service.sentMessages[0].code,
        /^\d{6}$/
      );

      const verified =
        await service.post(
          "/api/email-otp/verify",
          {
            email:
              "person@example.com",

            purpose:
              "signup",

            code:
              service
                .sentMessages[0]
                .code
          }
        );

      assert.equal(
        verified.status,
        200
      );

      assert.equal(
        verified.body.verified,
        true
      );

      assert.ok(
        verified.body
          .verificationToken
      );

      assert.deepEqual(
        service.otp.verifyToken(
          verified.body
            .verificationToken,

          "signup"
        ),

        {
          email:
            "person@example.com",

          purpose:
            "signup"
        }
      );

      const reused =
        await service.post(
          "/api/email-otp/verify",
          {
            email:
              "person@example.com",

            purpose:
              "signup",

            code:
              service
                .sentMessages[0]
                .code
          }
        );

      assert.equal(
        reused.status,
        400
      );

      assert.match(
        reused.body.error,
        /invalid or expired/i
      );
    } finally {
      await service.close();
    }
  }
);

test(
  "counts incorrect attempts and removes the OTP at the limit",
  async () => {
    const service =
      await startTestService({
        config: {
          maxAttempts: 2
        }
      });

    try {
      await service.post(
        "/api/email-otp/request",
        {
          email:
            "attempts@example.com",

          purpose:
            "signin"
        }
      );

      const issuedCode =
        service.sentMessages[0].code;

      const wrongCode =
        issuedCode === "000000"
          ? "111111"
          : "000000";

      const firstAttempt =
        await service.post(
          "/api/email-otp/verify",
          {
            email:
              "attempts@example.com",

            purpose:
              "signin",

            code:
              wrongCode
          }
        );

      assert.equal(
        firstAttempt.status,
        400
      );

      assert.equal(
        firstAttempt.body
          .attemptsRemaining,
        1
      );

      const stored =
        await service.store.get(
          "signin:attempts@example.com"
        );

      assert.equal(
        stored.attempts,
        1
      );

      const secondAttempt =
        await service.post(
          "/api/email-otp/verify",
          {
            email:
              "attempts@example.com",

            purpose:
              "signin",

            code:
              wrongCode
          }
        );

      assert.equal(
        secondAttempt.status,
        400
      );

      assert.equal(
        secondAttempt.body
          .attemptsRemaining,
        0
      );

      assert.equal(
        await service.store.get(
          "signin:attempts@example.com"
        ),
        null
      );
    } finally {
      await service.close();
    }
  }
);

test(
  "rejects another request during the resend cooldown",
  async () => {
    const service =
      await startTestService();

    try {
      const request = {
        email:
          "cooldown@example.com",

        purpose:
          "signup"
      };

      assert.equal(
        (
          await service.post(
            "/api/email-otp/request",
            request
          )
        ).status,
        200
      );

      const repeated =
        await service.post(
          "/api/email-otp/request",
          request
        );

      assert.equal(
        repeated.status,
        429
      );

      assert.ok(
        repeated.body
          .retryAfterSeconds > 0
      );

      assert.equal(
        service.sentMessages.length,
        1
      );
    } finally {
      await service.close();
    }
  }
);

test(
  "deletes a stored OTP when email delivery fails",
  async () => {
    const deliveryFailure =
      new Error(
        "SMTP unavailable"
      );

    deliveryFailure.code =
      "SMTP_NOT_CONFIGURED";

    const service =
      await startTestService({
        emailSender: {
          async sendOtp() {
            throw deliveryFailure;
          }
        }
      });

    try {
      const response =
        await service.post(
          "/api/email-otp/request",
          {
            email:
              "failure@example.com",

            purpose:
              "signup"
          }
        );

      assert.equal(
        response.status,
        503
      );

      assert.equal(
        await service.store.get(
          "signup:failure@example.com"
        ),
        null
      );
    } finally {
      await service.close();
    }
  }
);

test(
  "rejects and deletes an expired OTP",
  async () => {
    const service =
      await startTestService();

    try {
      await service.post(
        "/api/email-otp/request",
        {
          email:
            "expired@example.com",

          purpose:
            "signup"
        }
      );

      const key =
        "signup:expired@example.com";

      const record =
        await service.store.get(key);

      record.expiresAt =
        new Date(Date.now() - 1);

      await service.store.put(
        key,
        record
      );

      const response =
        await service.post(
          "/api/email-otp/verify",
          {
            email:
              "expired@example.com",

            purpose:
              "signup",

            code:
              service
                .sentMessages[0]
                .code
          }
        );

      assert.equal(
        response.status,
        400
      );

      assert.match(
        response.body.error,
        /invalid or expired/i
      );

      assert.equal(
        await service.store.get(key),
        null
      );
    } finally {
      await service.close();
    }
  }
);

test(
  "Mongo store never writes the immutable _id field",
  async () => {
    const store =
      new MongoOtpStore(
        "mongodb://unused",
        "unused"
      );

    let update;

    store.otps = {
      async updateOne(
        filter,
        document,
        options
      ) {
        update = {
          filter,
          document,
          options
        };
      }
    };

    await store.put(
      "signup:mongo@example.com",
      {
        _id:
          "immutable-mongo-id",

        codeHash:
          "hash",

        attempts:
          1
      }
    );

    assert.deepEqual(
      update.filter,
      {
        key:
          "signup:mongo@example.com"
      }
    );

    assert.equal(
      update.options.upsert,
      true
    );

    assert.equal(
      update.document.$set._id,
      undefined
    );

    assert.equal(
      update.document.$set.key,
      "signup:mongo@example.com"
    );
  }
);