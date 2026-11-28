import assert from "node:assert/strict";
import {
  authenticateAdminRequest,
  normalizeCouponDoc,
  buildCouponFirestoreFields,
  incrementCouponCounters,
  recordCouponApplication,
  recordCouponPaymentInitiation,
  markCouponRedemptionClaimed,
  markCouponRedemptionFailed,
  markCouponRedemptionRefunded,
  computeCouponAnalytics,
  redemptionsToCsv
} from "./src/couponSystem.js";

let passed = 0;
let failed = 0;

async function test(name, fn) {
  try {
    await fn();
    console.log(`  ✅ PASS: ${name}`);
    passed++;
  } catch (err) {
    console.error(`  ❌ FAIL: ${name}\n    ${err?.stack || err}`);
    failed++;
  }
}

function createMockHelpers() {
  const store = new Map();
  return {
    store,
    async getFirestoreDocument(docPath) {
      const entry = store.get(docPath);
      if (!entry) return { exists: false };
      return { exists: true, fields: structuredClone(entry.fields), updateTime: entry.updateTime };
    },
    async listFirestoreDocuments(collectionId) {
      const results = [];
      for (const [k, v] of store.entries()) {
        if (k.startsWith(collectionId + "/")) {
          results.push({ name: `projects/test/databases/(default)/documents/${k}`, fields: structuredClone(v.fields) });
        }
      }
      return results;
    },
    async createFirestoreDocumentIfAbsent(docPath, fields) {
      if (store.has(docPath)) throw new Error("409 ALREADY_EXISTS");
      store.set(docPath, { fields: structuredClone(fields), updateTime: `ut_${Date.now()}_${Math.random()}` });
    },
    async patchFirestoreDocument(docPath, fields) {
      const existing = store.get(docPath) || { fields: {} };
      store.set(docPath, {
        fields: { ...existing.fields, ...structuredClone(fields) },
        updateTime: `ut_${Date.now()}_${Math.random()}`
      });
    },
    async patchFirestoreDocumentWithPrecondition(docPath, fields, _paths, updateTime) {
      const existing = store.get(docPath);
      if (!existing || existing.updateTime !== updateTime) {
        throw new Error("412 FAILED_PRECONDITION");
      }
      store.set(docPath, {
        fields: { ...existing.fields, ...structuredClone(fields) },
        updateTime: `ut_${Date.now()}_${Math.random()}`
      });
    },
    async queryFirestoreCollection(collectionId, filters) {
      const docs = await this.listFirestoreDocuments(collectionId);
      return docs.filter((doc) =>
        filters.every((flt) => doc.fields?.[flt.field]?.stringValue === flt.value?.stringValue)
      );
    }
  };
}

async function run() {
  console.log("\n🧪 Running Coupon Management & Analytics Test Suite...\n");

  await test("Admin Auth: enforces Firebase ID token verification and ADMIN_UIDS allowlist", async () => {
    const env = { ADMIN_UIDS: "admin_uid_1, admin_uid_2" };
    const mockVerify = async (req) => {
      const token = (req.headers.get("Authorization") || "").slice(7).trim();
      if (token === "valid_admin_token") return { uid: "admin_uid_1", email: "admin@reelfocus.app" };
      if (token === "valid_user_token") return { uid: "regular_user_99", email: "user@example.com" };
      if (token === "expired_token") throw new Error("Firebase ID token has expired");
      throw new Error("Invalid Firebase ID token");
    };

    // Missing ADMIN_UIDS -> 503
    assert.equal((await authenticateAdminRequest(new Request("https://x/api/admin/coupons"), {}, mockVerify)).status, 503);
    // Missing Authorization header -> 401
    assert.equal((await authenticateAdminRequest(new Request("https://x/api/admin/coupons"), env, mockVerify)).status, 401);
    // Invalid token -> 401
    assert.equal(
      (await authenticateAdminRequest(new Request("https://x/api/admin/coupons", { headers: { Authorization: "Bearer bad_token" } }), env, mockVerify)).status,
      401
    );
    // Expired token -> 401
    assert.equal(
      (await authenticateAdminRequest(new Request("https://x/api/admin/coupons", { headers: { Authorization: "Bearer expired_token" } }), env, mockVerify)).status,
      401
    );
    // Valid Firebase non-admin token -> 403
    assert.equal(
      (await authenticateAdminRequest(new Request("https://x/api/admin/coupons", { headers: { Authorization: "Bearer valid_user_token" } }), env, mockVerify)).status,
      403
    );
    // Valid Firebase admin token -> authorized: true
    const ok = await authenticateAdminRequest(
      new Request("https://x/api/admin/coupons", { headers: { Authorization: "Bearer valid_admin_token" } }),
      env,
      mockVerify
    );
    assert.equal(ok.authorized, true);
    assert.equal(ok.uid, "admin_uid_1");
  });

  await test("Claim Counting Lifecycle: application -> payment initiation -> claim -> renewal -> refund", async () => {
    const helpers = createMockHelpers();
    const coupon = { code: "LAUNCH50", isActive: true, initialPrice: 1900, renewalPrice: 2900, standardPrice: 3900, maxClaims: 10, perUserLimit: 1 };
    await helpers.createFirestoreDocumentIfAbsent("coupons/LAUNCH50", buildCouponFirestoreFields(coupon), {});

    // 1. Apply coupon
    const redId = await recordCouponApplication("uid_1", "u1@example.com", coupon, {}, helpers);
    assert.ok(redId);

    // 2. Initiate payment
    await recordCouponPaymentInitiation("uid_1", "u1@example.com", coupon, "sub_1", "monthly", {}, helpers);

    // 3. Verify initial payment (CLAIMED)
    const claimRes = await markCouponRedemptionClaimed("uid_1", "LAUNCH50", "sub_1", "pay_1", 1900, false, coupon, {}, helpers);
    assert.equal(claimRes.updated, true);

    // 4. Duplicate webhook/verification for same payment is idempotent
    const dupRes = await markCouponRedemptionClaimed("uid_1", "LAUNCH50", "sub_1", "pay_1", 1900, false, coupon, {}, helpers);
    assert.equal(dupRes.alreadyProcessed, true);

    // 5. Renewal payment
    const renRes = await markCouponRedemptionClaimed("uid_1", "LAUNCH50", "sub_1", "pay_2", 2900, true, coupon, {}, helpers);
    assert.equal(renRes.updated, true);

    // 6. Duplicate renewal webhook is idempotent
    const dupRen = await markCouponRedemptionClaimed("uid_1", "LAUNCH50", "sub_1", "pay_2", 2900, true, coupon, {}, helpers);
    assert.equal(dupRen.alreadyProcessed, true);

    // 7. Refund
    const refRes = await markCouponRedemptionRefunded("uid_1", "LAUNCH50", "sub_1", "pay_1", "rfnd_1", 1900, coupon, {}, helpers);
    assert.equal(refRes.updated, true);

    // 8. Duplicate refund is idempotent
    const dupRef = await markCouponRedemptionRefunded("uid_1", "LAUNCH50", "sub_1", "pay_1", "rfnd_1", 1900, coupon, {}, helpers);
    assert.equal(dupRef.alreadyProcessed, true);

    const doc = await helpers.getFirestoreDocument("coupons/LAUNCH50");
    const analytics = computeCouponAnalytics(normalizeCouponDoc(doc));
    assert.equal(analytics.totalApplications, 1);
    assert.equal(analytics.totalPaymentAttempts, 1);
    assert.equal(analytics.successfulClaims, 1);
    assert.equal(analytics.refundCount, 1);
    assert.equal(analytics.netSuccessfulClaims, 0);
    assert.equal(analytics.initialRevenuePaise, 1900);
    assert.equal(analytics.renewalRevenuePaise, 2900);
    assert.equal(analytics.totalRevenuePaise, 4800);
    assert.equal(analytics.netRevenuePaise, 2900);
  });

  await test("Failed & Abandoned payments do not increment successfulClaims", async () => {
    const helpers = createMockHelpers();
    const coupon = { code: "PROMO19", isActive: true, initialPrice: 1900, renewalPrice: 2900, standardPrice: 3900 };
    await recordCouponApplication("uid_2", null, coupon, {}, helpers);
    await recordCouponPaymentInitiation("uid_2", null, coupon, "sub_2", "monthly", {}, helpers);
    await markCouponRedemptionFailed("uid_2", "PROMO19", "sub_2", "pay_fail_2", "FAILED", coupon, {}, helpers);

    // Duplicate failure event is ignored
    const dupFail = await markCouponRedemptionFailed("uid_2", "PROMO19", "sub_2", "pay_fail_2", "FAILED", coupon, {}, helpers);
    assert.equal(dupFail.alreadyTerminal, true);

    const doc = await helpers.getFirestoreDocument("coupons/PROMO19");
    const analytics = computeCouponAnalytics(normalizeCouponDoc(doc));
    assert.equal(analytics.totalApplications, 1);
    assert.equal(analytics.totalPaymentAttempts, 1);
    assert.equal(analytics.failedPayments, 1);
    assert.equal(analytics.successfulClaims, 0);
  });

  await test("CSV Export formats redemption records cleanly", () => {
    const csv = redemptionsToCsv([
      {
        redemptionId: "red_1",
        couponCode: "PROMO19",
        userId: "uid_1",
        userEmail: "a@b.com",
        appliedAt: "2026-11-27T00:00:00.000Z",
        originalPrice: 3900,
        discountedPrice: 1900,
        razorpayPaymentId: "pay_1",
        paymentStatus: "CLAIMED",
        paymentVerifiedAt: "2026-11-27T00:01:00.000Z",
        subscriptionId: "sub_1",
        refundStatus: "NONE",
        renewalCount: 0,
        renewalRevenuePaise: 0,
        updatedAt: "2026-11-27T00:01:00.000Z"
      }
    ]);
    assert.ok(csv.includes("redemptionId,couponCode,userId"));
    assert.ok(csv.includes("red_1,PROMO19,uid_1,a@b.com"));
  });

  await test("Atomic Batch & MaxClaims Enforcement: rejects missing paymentId and enforces maxClaims at commit time", async () => {
    const helpers = createMockHelpers();
    let batchCalls = 0;
    helpers.commitAtomicBatch = async (writes) => {
      batchCalls++;
      for (const w of writes) {
        const docPath = w.update.name.split("/documents/")[1];
        const existing = helpers.store.get(docPath);
        if (w.currentDocument?.exists === false && existing) throw new Error("409 ALREADY_EXISTS");
        if (w.currentDocument?.updateTime && (!existing || existing.updateTime !== w.currentDocument.updateTime)) {
          throw new Error("412 FAILED_PRECONDITION");
        }
        helpers.store.set(docPath, { fields: structuredClone(w.update.fields), updateTime: `ut_${Date.now()}_${Math.random()}` });
      }
    };

    const coupon = { code: "LIMITED1", isActive: true, initialPrice: 1900, renewalPrice: 2900, standardPrice: 3900, maxClaims: 1, perUserLimit: 1 };
    await helpers.createFirestoreDocumentIfAbsent("coupons/LIMITED1", buildCouponFirestoreFields(coupon), {});

    // Missing paymentId cannot be claimed
    const noPay = await markCouponRedemptionClaimed("uid_a", "LIMITED1", "sub_a", "", 1900, false, coupon, {}, helpers);
    assert.equal(noPay.updated, false);
    assert.equal(noPay.reason, "MISSING_REQUIRED_FIELDS");

    // First claim succeeds in a single atomic batch
    const first = await markCouponRedemptionClaimed("uid_a", "LIMITED1", "sub_a", "pay_a", 1900, false, coupon, {}, helpers);
    assert.equal(first.updated, true);
    assert.equal(batchCalls, 1);

    // Second user attempting to claim LIMITED1 (maxClaims = 1) is rejected at commit time
    const second = await markCouponRedemptionClaimed("uid_b", "LIMITED1", "sub_b", "pay_b", 1900, false, coupon, {}, helpers);
    assert.equal(second.updated, false);
    assert.equal(second.reason, "MAX_CLAIMS_REACHED");
  });

  await test("CORS & Preflight: allows http://localhost:8000 for /api/admin/* including OPTIONS, 401, 403", async () => {
    const workerModule = await import("./src/index.js");
    const worker = workerModule.default;

    // 1. OPTIONS preflight from http://localhost:8000
    const preflightRes = await worker.fetch(
      new Request("https://refocus-razorpay-worker.workers.dev/api/admin/analytics", {
        method: "OPTIONS",
        headers: {
          Origin: "http://localhost:8000",
          "Access-Control-Request-Method": "PATCH",
          "Access-Control-Request-Headers": "Authorization, Content-Type"
        }
      }),
      { ENVIRONMENT: "test", ADMIN_UIDS: "admin_1" }
    );
    assert.equal(preflightRes.status, 204);
    assert.equal(preflightRes.headers.get("Access-Control-Allow-Origin"), "http://localhost:8000");
    assert.ok(preflightRes.headers.get("Access-Control-Allow-Methods").includes("PATCH"));
    assert.ok(preflightRes.headers.get("Access-Control-Allow-Headers").includes("Authorization"));

    // 2. Unauthenticated GET /api/admin/analytics from http://localhost:8000 returns 401 WITH CORS headers
    const unauthRes = await worker.fetch(
      new Request("https://refocus-razorpay-worker.workers.dev/api/admin/analytics", {
        method: "GET",
        headers: { Origin: "http://localhost:8000" }
      }),
      { ENVIRONMENT: "test", ADMIN_UIDS: "admin_1" }
    );
    assert.equal(unauthRes.status, 401);
    assert.equal(unauthRes.headers.get("Access-Control-Allow-Origin"), "http://localhost:8000");
  });

  console.log(`\n========================================`);
  console.log(`Coupon System Test Results: ${passed} Passed, ${failed} Failed`);
  console.log(`========================================\n`);
  if (failed > 0) process.exit(1);
}

run();
