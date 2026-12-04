const path = require("node:path");

require("dotenv").config({
    path: path.join(__dirname, ".env")
});

const express = require("express");

const { createEmailOtp } = require("./src");
const config = require("./src/config");

const app = express();

const dns = require('node:dns');
dns.setServers(['8.8.8.8', '1.1.1.1']);


app.disable("x-powered-by");

app.use(express.json({
    limit: "10kb"
}));

async function startServer() {

    const otp = createEmailOtp();

    await otp.connect();

    // Health check
    app.get("/health", (req, res) => {

        res.status(200).json({
            status: "UP",
            service: "Universal Email OTP",
            timestamp: new Date().toISOString()
        });

    });

    // Mount existing OTP routes
    app.use("/api/email-otp", otp.router);

    // Handle unknown endpoints
    app.use((req, res) => {

        res.status(404).json({
            error: "Endpoint not found"
        });

    });

    // Start HTTP server
    const server = app.listen(
        config.port,
        "127.0.0.1",
        () => {

            console.log(
                "========================================"
            );

            console.log(
                "Universal Email OTP Service"
            );

            console.log(
                `Running on http://127.0.0.1:${config.port}`
            );

            console.log(
                "========================================"
            );

        }
    );

    // Graceful shutdown
    let shuttingDown = false;

    function shutdown() {

        if (shuttingDown) return;

        shuttingDown = true;

        console.log("Shutting down OTP service...");

        server.close(async () => {

            try {

                await otp.close();

                process.exit(0);

            } catch (error) {

                console.error(
                    "Shutdown error:",
                    error.message
                );

                process.exit(1);
            }

        });

    }

    process.on("SIGINT", shutdown);
    process.on("SIGTERM", shutdown);

}

startServer().catch((error) => {

    console.error(
        "Failed to start OTP service:",
        error.message
    );

    process.exit(1);

});