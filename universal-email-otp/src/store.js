const { MongoClient } = require("mongodb");

class MemoryOtpStore {
  constructor() { this.records = new Map(); this.requests = new Map(); }
  async connect() {}
  async close() {}
  async get(key) { return this.records.get(key) || null; }
  async put(key, value) { this.records.set(key, value); }
  async delete(key) { this.records.delete(key); }
  async countRequests(key, since) {
    const arr = (this.requests.get(key) || []).filter(t => t >= since);
    this.requests.set(key, arr);
    return arr.length;
  }
  async addRequest(key, at) {
    const arr = (this.requests.get(key) || []).filter(t => t > at - 3600000);
    arr.push(at); this.requests.set(key, arr);
  }
}

class MongoOtpStore {
  constructor(uri, database) {
    this.uri = uri; this.databaseName = database;
    this.client = null; this.otps = null; this.requests = null;
  }
  async connect() {
    this.client = new MongoClient(this.uri);
    await this.client.connect();
    const db = this.client.db(this.databaseName);
    this.otps = db.collection("email_otps");
    this.requests = db.collection("email_otp_requests");
    await this.otps.createIndex({ key: 1 }, { unique: true });
    await this.otps.createIndex({ expiresAt: 1 }, { expireAfterSeconds: 0 });
    await this.requests.createIndex({ createdAt: 1 }, { expireAfterSeconds: 3600 });
    await this.requests.createIndex({ key: 1, createdAt: 1 });
  }
  async close() { if (this.client) await this.client.close(); }
  async get(key) { return this.otps.findOne({ key }); }
  async put(key, value) {
    const record = { ...value };

    delete record._id;

    await this.otps.updateOne(
      { key },
      { $set: { ...record, key } },
      { upsert: true }
    );
  }
  async delete(key) { await this.otps.deleteOne({ key }); }
  async countRequests(key, since) {
    return this.requests.countDocuments({ key, createdAt: { $gte: new Date(since) } });
  }
  async addRequest(key, at) {
    await this.requests.insertOne({ key, createdAt: new Date(at) });
  }
}

function createStore(config) {
  if (config.mongoUri) return new MongoOtpStore(config.mongoUri, config.mongoDatabase);
  if (config.nodeEnv === "production") {
    throw new Error("MONGODB_URI is required in production; in-memory OTP storage is only for local development.");
  }
  console.warn("[email-otp] Using in-memory storage. OTPs are lost on restart; configure MongoDB for production.");
  return new MemoryOtpStore();
}

module.exports = { createStore, MemoryOtpStore, MongoOtpStore };