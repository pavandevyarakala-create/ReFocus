// ===========================================================================
// COUPON MANAGEMENT, CLAIM COUNTING & ANALYTICS SYSTEM
// ===========================================================================

export function timingSafeEqualStr(a, b) {
  if (typeof a !== "string" || typeof b !== "string") return false;
  if (a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) {
    diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  }
  return diff === 0;
}

export async function authenticateAdminRequest(request, env, verifyFirebaseFn) {
  const rawAdminUids = env?.ADMIN_UIDS;
  if (!rawAdminUids || typeof rawAdminUids !== "string") {
    return { authorized: false, status: 503, error: "Admin allowlist (ADMIN_UIDS) is not configured." };
  }
  const allowlist = new Set(
    rawAdminUids.split(",").map((u) => u.trim()).filter(Boolean)
  );
  if (allowlist.size === 0) {
    return { authorized: false, status: 503, error: "Admin allowlist (ADMIN_UIDS) is empty." };
  }

  const authHeader = request.headers.get("Authorization") || "";
  if (!authHeader.startsWith("Bearer ")) {
    return { authorized: false, status: 401, error: "Missing or invalid Bearer token." };
  }

  let payload;
  try {
    payload = await verifyFirebaseFn(request, env);
  } catch (err) {
    return { authorized: false, status: 401, error: err?.message || "Invalid or expired Firebase ID token." };
  }

  const uid = payload?.uid;
  if (!uid || !allowlist.has(uid)) {
    return { authorized: false, status: 403, error: "Forbidden: Account is not in the admin allowlist." };
  }

  return { authorized: true, uid, email: payload?.email || null };
}

function getIntField(fields, key, fallback = 0) {
  const val = fields?.[key]?.integerValue;
  if (val === undefined || val === null) return fallback;
  const parsed = parseInt(val, 10);
  return Number.isFinite(parsed) ? parsed : fallback;
}

function getBoolField(fields, key, fallback = false) {
  const val = fields?.[key]?.booleanValue;
  return typeof val === "boolean" ? val : fallback;
}

function getStrField(fields, key, fallback = null) {
  const val = fields?.[key]?.stringValue;
  return typeof val === "string" ? val : fallback;
}

function getTsField(fields, key, fallback = null) {
  const val = fields?.[key]?.timestampValue;
  return typeof val === "string" ? val : fallback;
}

export function normalizeCouponDoc(doc, env = null) {
  const fields = doc?.fields || {};
  const code = getStrField(fields, "code", "");
  if (!code) return null;

  const isActive = fields.isActive !== undefined
    ? getBoolField(fields, "isActive", true)
    : getBoolField(fields, "active", true);

  const initialPrice = getIntField(fields, "initialPrice", getIntField(fields, "introAmountPaise", 1900));
  const renewalPrice = getIntField(fields, "renewalPrice", getIntField(fields, "renewalAmountPaise", 2900));
  const standardPrice = getIntField(fields, "standardPrice", getIntField(fields, "standardAmountPaise", 3900));
  const yearlyInitialPrice = getIntField(fields, "yearlyInitialPrice", getIntField(fields, "yearlyIntroAmountPaise", 24900));
  const yearlyRenewalPrice = getIntField(fields, "yearlyRenewalPrice", getIntField(fields, "yearlyRenewalAmountPaise", 24900));
  const yearlyStandardPrice = getIntField(fields, "yearlyStandardPrice", getIntField(fields, "yearlyStandardAmountPaise", 34900));
  const maxClaims = getIntField(fields, "maxClaims", getIntField(fields, "maxRedemptions", 0));

  return {
    code,
    isActive,
    active: isActive,
    discountType: getStrField(fields, "discountType", "INTRO_DISCOUNT"),
    description: getStrField(fields, "description", ""),
    initialPrice,
    renewalPrice,
    standardPrice,
    yearlyInitialPrice,
    yearlyRenewalPrice,
    yearlyStandardPrice,
    introAmountPaise: initialPrice,
    renewalAmountPaise: renewalPrice,
    standardAmountPaise: standardPrice,
    yearlyIntroAmountPaise: yearlyInitialPrice,
    yearlyRenewalAmountPaise: yearlyRenewalPrice,
    yearlyStandardAmountPaise: yearlyStandardPrice,
    discountPaise: getIntField(fields, "discountPaise", Math.max(0, standardPrice - initialPrice)),
    discountCycles: getIntField(fields, "discountCycles", 3),
    maxClaims,
    maxRedemptions: maxClaims,
    perUserLimit: getIntField(fields, "perUserLimit", 1),
    successfulClaims: getIntField(fields, "successfulClaims", 0),
    totalApplications: getIntField(fields, "totalApplications", 0),
    totalPaymentAttempts: getIntField(fields, "totalPaymentAttempts", 0),
    failedPayments: getIntField(fields, "failedPayments", 0),
    abandonedCheckouts: getIntField(fields, "abandonedCheckouts", 0),
    refundCount: getIntField(fields, "refundCount", 0),
    totalRevenuePaise: getIntField(fields, "totalRevenuePaise", 0),
    initialRevenuePaise: getIntField(fields, "initialRevenuePaise", 0),
    renewalRevenuePaise: getIntField(fields, "renewalRevenuePaise", 0),
    refundedRevenuePaise: getIntField(fields, "refundedRevenuePaise", 0),
    planId: getStrField(fields, "planId", null),
    offerId: getStrField(fields, "offerId", env?.RAZORPAY_COUPON_OFFER_ID || null),
    expiresAt: getTsField(fields, "expiresAt", null),
    createdAt: getTsField(fields, "createdAt", null),
    updatedAt: getTsField(fields, "updatedAt", null)
  };
}

export function buildCouponFirestoreFields(coupon, nowIso = new Date().toISOString()) {
  const initialPrice = Number.isFinite(coupon.initialPrice) ? coupon.initialPrice : (coupon.introAmountPaise ?? 1900);
  const renewalPrice = Number.isFinite(coupon.renewalPrice) ? coupon.renewalPrice : (coupon.renewalAmountPaise ?? 2900);
  const standardPrice = Number.isFinite(coupon.standardPrice) ? coupon.standardPrice : (coupon.standardAmountPaise ?? 3900);
  const yearlyInitialPrice = Number.isFinite(coupon.yearlyInitialPrice) ? coupon.yearlyInitialPrice : (coupon.yearlyIntroAmountPaise ?? 24900);
  const yearlyRenewalPrice = Number.isFinite(coupon.yearlyRenewalPrice) ? coupon.yearlyRenewalPrice : (coupon.yearlyRenewalAmountPaise ?? 24900);
  const yearlyStandardPrice = Number.isFinite(coupon.yearlyStandardPrice) ? coupon.yearlyStandardPrice : (coupon.yearlyStandardAmountPaise ?? 34900);
  const maxClaims = Number.isFinite(coupon.maxClaims) ? coupon.maxClaims : (coupon.maxRedemptions ?? 0);
  const isActive = coupon.isActive !== undefined ? Boolean(coupon.isActive) : (coupon.active !== undefined ? Boolean(coupon.active) : true);

  const fields = {
    code: { stringValue: String(coupon.code).trim().toUpperCase() },
    isActive: { booleanValue: isActive },
    discountType: { stringValue: String(coupon.discountType || "INTRO_DISCOUNT") },
    description: { stringValue: String(coupon.description || "") },
    initialPrice: { integerValue: String(initialPrice) },
    renewalPrice: { integerValue: String(renewalPrice) },
    standardPrice: { integerValue: String(standardPrice) },
    yearlyInitialPrice: { integerValue: String(yearlyInitialPrice) },
    yearlyRenewalPrice: { integerValue: String(yearlyRenewalPrice) },
    yearlyStandardPrice: { integerValue: String(yearlyStandardPrice) },
    discountPaise: { integerValue: String(Number.isFinite(coupon.discountPaise) ? coupon.discountPaise : Math.max(0, standardPrice - initialPrice)) },
    discountCycles: { integerValue: String(Number.isFinite(coupon.discountCycles) ? coupon.discountCycles : 3) },
    maxClaims: { integerValue: String(maxClaims) },
    perUserLimit: { integerValue: String(Number.isFinite(coupon.perUserLimit) ? coupon.perUserLimit : 1) },
    successfulClaims: { integerValue: String(coupon.successfulClaims ?? 0) },
    totalApplications: { integerValue: String(coupon.totalApplications ?? 0) },
    totalPaymentAttempts: { integerValue: String(coupon.totalPaymentAttempts ?? 0) },
    failedPayments: { integerValue: String(coupon.failedPayments ?? 0) },
    abandonedCheckouts: { integerValue: String(coupon.abandonedCheckouts ?? 0) },
    refundCount: { integerValue: String(coupon.refundCount ?? 0) },
    totalRevenuePaise: { integerValue: String(coupon.totalRevenuePaise ?? 0) },
    initialRevenuePaise: { integerValue: String(coupon.initialRevenuePaise ?? 0) },
    renewalRevenuePaise: { integerValue: String(coupon.renewalRevenuePaise ?? 0) },
    refundedRevenuePaise: { integerValue: String(coupon.refundedRevenuePaise ?? 0) },
    createdAt: { timestampValue: coupon.createdAt || nowIso },
    updatedAt: { timestampValue: nowIso }
  };

  if (coupon.expiresAt) {
    fields.expiresAt = { timestampValue: new Date(coupon.expiresAt).toISOString() };
  }
  if (coupon.planId) {
    fields.planId = { stringValue: String(coupon.planId) };
  }
  if (coupon.offerId) {
    fields.offerId = { stringValue: String(coupon.offerId) };
  }
  return fields;
}

export async function incrementCouponCounters(code, deltas, fallbackCoupon, env, helpers) {
  if (!code || !deltas) return { success: false };
  const normalizedCode = code.trim().toUpperCase();
  const docPath = `coupons/${normalizedCode}`;
  const nowIso = new Date().toISOString();

  for (let attempt = 1; attempt <= 4; attempt++) {
    try {
      const existing = await helpers.getFirestoreDocument(docPath, env);
      let baseFields;
      let currentUpdateTime = null;

      if (existing && existing.exists && existing.fields && Object.keys(existing.fields).length > 0) {
        baseFields = { ...existing.fields };
        currentUpdateTime = existing.updateTime || null;
      } else {
        const seed = fallbackCoupon || { code: normalizedCode, isActive: true };
        baseFields = buildCouponFirestoreFields(seed, nowIso);
      }

      const counterKeys = [
        "successfulClaims",
        "totalApplications",
        "totalPaymentAttempts",
        "failedPayments",
        "abandonedCheckouts",
        "refundCount",
        "totalRevenuePaise",
        "initialRevenuePaise",
        "renewalRevenuePaise",
        "refundedRevenuePaise"
      ];

      for (const key of counterKeys) {
        if (typeof deltas[key] === "number" && deltas[key] !== 0) {
          const prev = getIntField(baseFields, key, 0);
          const next = Math.max(0, prev + deltas[key]);
          baseFields[key] = { integerValue: String(next) };
        }
      }
      baseFields.updatedAt = { timestampValue: nowIso };

      if (currentUpdateTime) {
        await helpers.patchFirestoreDocumentWithPrecondition(docPath, baseFields, Object.keys(baseFields), currentUpdateTime, env);
      } else {
        await helpers.createFirestoreDocumentIfAbsent(docPath, baseFields, env);
      }
      return { success: true };
    } catch (err) {
      const msg = err?.message || "";
      const isConflict = msg.includes("412") || msg.includes("409") || msg.includes("ALREADY_EXISTS") || msg.includes("FAILED_PRECONDITION");
      if (isConflict && attempt < 4) {
        continue;
      }
      console.warn(`incrementCouponCounters(${normalizedCode}) failed:`, msg);
      return { success: false, error: msg };
    }
  }
  return { success: false };
}

export async function recordCouponApplication(uid, email, coupon, env, helpers) {
  if (!uid || !coupon?.code) return null;
  const nowIso = new Date().toISOString();
  const redemptionId = `red_${uid.slice(0, 8)}_${coupon.code}_${Date.now()}_${Math.random().toString(36).slice(2, 7)}`;

  const fields = {
    redemptionId: { stringValue: redemptionId },
    couponCode: { stringValue: coupon.code },
    userId: { stringValue: uid },
    appliedAt: { timestampValue: nowIso },
    originalPrice: { integerValue: String(coupon.standardAmountPaise ?? coupon.standardPrice ?? 3900) },
    discountedPrice: { integerValue: String(coupon.introAmountPaise ?? coupon.initialPrice ?? 1900) },
    paymentStatus: { stringValue: "APPLIED" },
    refundStatus: { stringValue: "NONE" },
    renewalCount: { integerValue: "0" },
    renewalRevenuePaise: { integerValue: "0" },
    updatedAt: { timestampValue: nowIso }
  };
  if (email) {
    fields.userEmail = { stringValue: email };
  }

  try {
    await helpers.createFirestoreDocumentIfAbsent(`coupon_redemptions/${redemptionId}`, fields, env);
    await incrementCouponCounters(coupon.code, { totalApplications: 1 }, coupon, env, helpers);
    return redemptionId;
  } catch (e) {
    console.warn("recordCouponApplication non-fatal error:", e?.message);
    return null;
  }
}

export async function recordCouponPaymentInitiation(uid, email, coupon, subscriptionId, planType, env, helpers) {
  if (!uid || !coupon?.code || !subscriptionId) return null;
  const nowIso = new Date().toISOString();
  const isYearly = planType === "yearly";
  const originalPrice = isYearly
    ? (coupon.yearlyStandardAmountPaise ?? coupon.yearlyStandardPrice ?? 34900)
    : (coupon.standardAmountPaise ?? coupon.standardPrice ?? 3900);
  const discountedPrice = isYearly
    ? (coupon.yearlyIntroAmountPaise ?? coupon.yearlyInitialPrice ?? 24900)
    : (coupon.introAmountPaise ?? coupon.initialPrice ?? 1900);

  try {
    // Try to find an existing APPLIED redemption for this user + coupon without a subscriptionId
    const existingDocs = await helpers.queryFirestoreCollection("coupon_redemptions", [
      { field: "userId", op: "EQUAL", value: { stringValue: uid } },
      { field: "couponCode", op: "EQUAL", value: { stringValue: coupon.code } }
    ], env);

    const appliedDoc = (existingDocs || []).find((d) =>
      d.fields?.paymentStatus?.stringValue === "APPLIED" && !d.fields?.subscriptionId?.stringValue
    );

    if (appliedDoc) {
      const docId = appliedDoc.name.split("/").pop();
      const patchFields = {
        subscriptionId: { stringValue: subscriptionId },
        paymentStatus: { stringValue: "PAYMENT_INITIATED" },
        originalPrice: { integerValue: String(originalPrice) },
        discountedPrice: { integerValue: String(discountedPrice) },
        updatedAt: { timestampValue: nowIso }
      };
      if (email && !appliedDoc.fields?.userEmail?.stringValue) {
        patchFields.userEmail = { stringValue: email };
      }
      await helpers.patchFirestoreDocument(`coupon_redemptions/${docId}`, patchFields, Object.keys(patchFields), env);
      await incrementCouponCounters(coupon.code, { totalPaymentAttempts: 1 }, coupon, env, helpers);
      return docId;
    }

    // Otherwise create a new redemption record directly in PAYMENT_INITIATED
    const redemptionId = `red_${subscriptionId}`;
    const fields = {
      redemptionId: { stringValue: redemptionId },
      couponCode: { stringValue: coupon.code },
      userId: { stringValue: uid },
      appliedAt: { timestampValue: nowIso },
      originalPrice: { integerValue: String(originalPrice) },
      discountedPrice: { integerValue: String(discountedPrice) },
      subscriptionId: { stringValue: subscriptionId },
      paymentStatus: { stringValue: "PAYMENT_INITIATED" },
      refundStatus: { stringValue: "NONE" },
      renewalCount: { integerValue: "0" },
      renewalRevenuePaise: { integerValue: "0" },
      updatedAt: { timestampValue: nowIso }
    };
    if (email) {
      fields.userEmail = { stringValue: email };
    }
    await helpers.createFirestoreDocumentIfAbsent(`coupon_redemptions/${redemptionId}`, fields, env);
    await incrementCouponCounters(coupon.code, { totalApplications: 1, totalPaymentAttempts: 1 }, coupon, env, helpers);
    return redemptionId;
  } catch (e) {
    console.warn("recordCouponPaymentInitiation non-fatal error:", e?.message);
    return null;
  }
}

export async function findRedemptionBySubscriptionOrUser(subscriptionId, uid, couponCode, env, helpers) {
  if (subscriptionId) {
    const bySub = await helpers.queryFirestoreCollection("coupon_redemptions", [
      { field: "subscriptionId", op: "EQUAL", value: { stringValue: subscriptionId } }
    ], env);
    if (bySub && bySub.length > 0) {
      return bySub[0];
    }
  }
  if (uid && couponCode) {
    const byUser = await helpers.queryFirestoreCollection("coupon_redemptions", [
      { field: "userId", op: "EQUAL", value: { stringValue: uid } },
      { field: "couponCode", op: "EQUAL", value: { stringValue: couponCode.trim().toUpperCase() } }
    ], env);
    if (byUser && byUser.length > 0) {
      return byUser[0];
    }
  }
  return null;
}

export async function markCouponRedemptionClaimed(uid, couponCode, subscriptionId, paymentId, amountPaise, isRenewal, fallbackCoupon, env, helpers) {
  if (!uid || !couponCode || !paymentId) return { updated: false, reason: "MISSING_REQUIRED_FIELDS" };
  const normalizedCode = couponCode.trim().toUpperCase();
  const nowIso = new Date().toISOString();
  const safeAmount = Number.isFinite(amountPaise) && amountPaise > 0 ? amountPaise : 0;
  const projectId = env?.FIREBASE_PROJECT_ID || "refocus-504119";

  for (let attempt = 1; attempt <= 4; attempt++) {
    try {
      const doc = await findRedemptionBySubscriptionOrUser(subscriptionId, uid, normalizedCode, env, helpers);
      const couponDocPath = `coupons/${normalizedCode}`;
      const existingCouponDoc = await helpers.getFirestoreDocument(couponDocPath, env);
      const couponExists = !!(existingCouponDoc && existingCouponDoc.exists && existingCouponDoc.fields && Object.keys(existingCouponDoc.fields).length > 0);
      const couponFields = couponExists
        ? { ...existingCouponDoc.fields }
        : buildCouponFirestoreFields(fallbackCoupon || { code: normalizedCode, isActive: true }, nowIso);

      let redemptionId;
      let redemptionFields;
      let redemptionPrecondition;
      let deltas;

      if (!doc) {
        redemptionId = subscriptionId ? `red_${subscriptionId}` : `red_${uid.slice(0, 8)}_${normalizedCode}_${Date.now()}`;
        redemptionFields = {
          redemptionId: { stringValue: redemptionId },
          couponCode: { stringValue: normalizedCode },
          userId: { stringValue: uid },
          appliedAt: { timestampValue: nowIso },
          originalPrice: { integerValue: String(fallbackCoupon?.standardAmountPaise ?? 3900) },
          discountedPrice: { integerValue: String(safeAmount || fallbackCoupon?.introAmountPaise || 1900) },
          subscriptionId: { stringValue: subscriptionId || "" },
          razorpayPaymentId: { stringValue: paymentId },
          paymentStatus: { stringValue: "CLAIMED" },
          paymentVerifiedAt: { timestampValue: nowIso },
          refundStatus: { stringValue: "NONE" },
          renewalCount: { integerValue: isRenewal ? "1" : "0" },
          renewalRevenuePaise: { integerValue: isRenewal ? String(safeAmount) : "0" },
          updatedAt: { timestampValue: nowIso }
        };
        if (isRenewal) {
          redemptionFields.lastRenewalPaymentId = { stringValue: paymentId };
          redemptionFields.lastRenewalAt = { timestampValue: nowIso };
        }
        redemptionPrecondition = { exists: false };
        deltas = isRenewal
          ? { totalRevenuePaise: safeAmount, renewalRevenuePaise: safeAmount }
          : { successfulClaims: 1, totalRevenuePaise: safeAmount, initialRevenuePaise: safeAmount };
      } else {
        redemptionId = doc.name.split("/").pop();
        const fields = doc.fields || {};
        const currentStatus = getStrField(fields, "paymentStatus", "");

        if (!isRenewal) {
          if (currentStatus === "CLAIMED" || currentStatus === "REFUNDED") {
            return { updated: false, alreadyProcessed: true };
          }
          redemptionFields = {
            ...fields,
            paymentStatus: { stringValue: "CLAIMED" },
            paymentVerifiedAt: { timestampValue: nowIso },
            razorpayPaymentId: { stringValue: paymentId },
            updatedAt: { timestampValue: nowIso }
          };
          if (subscriptionId) redemptionFields.subscriptionId = { stringValue: subscriptionId };
          if (safeAmount > 0) redemptionFields.discountedPrice = { integerValue: String(safeAmount) };
          deltas = { successfulClaims: 1, totalRevenuePaise: safeAmount, initialRevenuePaise: safeAmount };
        } else {
          const lastRenewalPayId = getStrField(fields, "lastRenewalPaymentId", "");
          if (lastRenewalPayId === paymentId) {
            return { updated: false, alreadyProcessed: true };
          }
          const prevRenewals = getIntField(fields, "renewalCount", 0);
          const prevRenewalRev = getIntField(fields, "renewalRevenuePaise", 0);
          redemptionFields = {
            ...fields,
            renewalCount: { integerValue: String(prevRenewals + 1) },
            renewalRevenuePaise: { integerValue: String(prevRenewalRev + safeAmount) },
            lastRenewalPaymentId: { stringValue: paymentId },
            lastRenewalAt: { timestampValue: nowIso },
            updatedAt: { timestampValue: nowIso }
          };
          deltas = { totalRevenuePaise: safeAmount, renewalRevenuePaise: safeAmount };
        }
        redemptionPrecondition = doc.updateTime ? { updateTime: doc.updateTime } : { exists: true };
      }

      // Enforce maxClaims atomically at commit time for initial claims
      const maxClaims = getIntField(couponFields, "maxClaims", fallbackCoupon?.maxClaims ?? 0);
      const currentClaims = getIntField(couponFields, "successfulClaims", 0);
      if (!isRenewal && maxClaims > 0 && currentClaims >= maxClaims) {
        return { updated: false, reason: "MAX_CLAIMS_REACHED" };
      }

      for (const [k, delta] of Object.entries(deltas)) {
        if (typeof delta === "number" && delta !== 0) {
          const prev = getIntField(couponFields, k, 0);
          couponFields[k] = { integerValue: String(Math.max(0, prev + delta)) };
        }
      }
      couponFields.updatedAt = { timestampValue: nowIso };

      if (typeof helpers.commitAtomicBatch === "function") {
        const redemptionFullName = `projects/${projectId}/databases/(default)/documents/coupon_redemptions/${redemptionId}`;
        const couponFullName = `projects/${projectId}/databases/(default)/documents/${couponDocPath}`;
        await helpers.commitAtomicBatch([
          {
            update: { name: redemptionFullName, fields: redemptionFields },
            currentDocument: redemptionPrecondition
          },
          {
            update: { name: couponFullName, fields: couponFields },
            currentDocument: couponExists && existingCouponDoc.updateTime ? { updateTime: existingCouponDoc.updateTime } : { exists: false }
          }
        ], env);
      } else {
        if (!doc) {
          await helpers.createFirestoreDocumentIfAbsent(`coupon_redemptions/${redemptionId}`, redemptionFields, env);
        } else {
          await helpers.patchFirestoreDocument(`coupon_redemptions/${redemptionId}`, redemptionFields, Object.keys(redemptionFields), env);
        }
        await incrementCouponCounters(normalizedCode, deltas, fallbackCoupon, env, helpers);
      }
      return { updated: true, redemptionId };
    } catch (e) {
      const msg = e?.message || "";
      const isConflict = msg.includes("412") || msg.includes("409") || msg.includes("ALREADY_EXISTS") || msg.includes("FAILED_PRECONDITION");
      if (isConflict && attempt < 4) {
        continue;
      }
      console.warn("markCouponRedemptionClaimed non-fatal error:", msg);
      return { updated: false, error: msg };
    }
  }
  return { updated: false, error: "MAX_RETRIES_EXCEEDED" };
}

export async function markCouponRedemptionFailed(uid, couponCode, subscriptionId, paymentId, statusType, fallbackCoupon, env, helpers) {
  if (!couponCode) return { updated: false };
  const normalizedCode = couponCode.trim().toUpperCase();
  const nowIso = new Date().toISOString();
  const targetStatus = statusType === "ABANDONED" ? "ABANDONED" : (statusType === "CANCELLED" ? "CANCELLED" : "FAILED");

  try {
    const doc = await findRedemptionBySubscriptionOrUser(subscriptionId, uid, normalizedCode, env, helpers);
    if (!doc) return { updated: false };

    const docId = doc.name.split("/").pop();
    const currentStatus = getStrField(doc.fields, "paymentStatus", "");
    if (["CLAIMED", "REFUNDED", "FAILED", "CANCELLED", "ABANDONED"].includes(currentStatus)) {
      return { updated: false, alreadyTerminal: true };
    }

    const patchFields = {
      paymentStatus: { stringValue: targetStatus },
      updatedAt: { timestampValue: nowIso }
    };
    if (paymentId) patchFields.razorpayPaymentId = { stringValue: paymentId };

    await helpers.patchFirestoreDocument(`coupon_redemptions/${docId}`, patchFields, Object.keys(patchFields), env);
    if (targetStatus === "ABANDONED") {
      await incrementCouponCounters(normalizedCode, { abandonedCheckouts: 1 }, fallbackCoupon, env, helpers);
    } else if (targetStatus === "FAILED") {
      await incrementCouponCounters(normalizedCode, { failedPayments: 1 }, fallbackCoupon, env, helpers);
    }
    return { updated: true, redemptionId: docId };
  } catch (e) {
    console.warn("markCouponRedemptionFailed non-fatal error:", e?.message);
    return { updated: false };
  }
}

export async function markCouponRedemptionRefunded(uid, couponCode, subscriptionId, paymentId, refundId, refundAmountPaise, fallbackCoupon, env, helpers) {
  if (!couponCode) return { updated: false };
  const normalizedCode = couponCode.trim().toUpperCase();
  const nowIso = new Date().toISOString();

  try {
    const doc = await findRedemptionBySubscriptionOrUser(subscriptionId, uid, normalizedCode, env, helpers);
    if (!doc) return { updated: false };

    const docId = doc.name.split("/").pop();
    const currentRefundStatus = getStrField(doc.fields, "refundStatus", "NONE");
    if (currentRefundStatus === "REFUNDED") {
      return { updated: false, alreadyProcessed: true };
    }

    const amount = Number.isFinite(refundAmountPaise) && refundAmountPaise > 0
      ? refundAmountPaise
      : getIntField(doc.fields, "discountedPrice", 0);

    const patchFields = {
      refundStatus: { stringValue: "REFUNDED" },
      paymentStatus: { stringValue: "REFUNDED" },
      refundId: { stringValue: refundId || "" },
      refundedAt: { timestampValue: nowIso },
      updatedAt: { timestampValue: nowIso }
    };

    await helpers.patchFirestoreDocument(`coupon_redemptions/${docId}`, patchFields, Object.keys(patchFields), env);
    await incrementCouponCounters(normalizedCode, {
      refundCount: 1,
      refundedRevenuePaise: amount
    }, fallbackCoupon, env, helpers);
    return { updated: true, redemptionId: docId };
  } catch (e) {
    console.warn("markCouponRedemptionRefunded non-fatal error:", e?.message);
    return { updated: false };
  }
}

export function normalizeRedemptionDoc(doc) {
  const f = doc?.fields || {};
  return {
    redemptionId: getStrField(f, "redemptionId", doc?.name?.split("/").pop() || ""),
    couponCode: getStrField(f, "couponCode", ""),
    userId: getStrField(f, "userId", ""),
    userEmail: getStrField(f, "userEmail", null),
    appliedAt: getTsField(f, "appliedAt", null),
    originalPrice: getIntField(f, "originalPrice", 0),
    discountedPrice: getIntField(f, "discountedPrice", 0),
    razorpayOrderId: getStrField(f, "razorpayOrderId", null),
    razorpayPaymentId: getStrField(f, "razorpayPaymentId", null),
    paymentStatus: getStrField(f, "paymentStatus", "UNKNOWN"),
    paymentVerifiedAt: getTsField(f, "paymentVerifiedAt", null),
    subscriptionId: getStrField(f, "subscriptionId", null),
    refundStatus: getStrField(f, "refundStatus", "NONE"),
    renewalCount: getIntField(f, "renewalCount", 0),
    renewalRevenuePaise: getIntField(f, "renewalRevenuePaise", 0),
    lastRenewalAt: getTsField(f, "lastRenewalAt", null),
    updatedAt: getTsField(f, "updatedAt", null)
  };
}

export function computeCouponAnalytics(coupon) {
  const successfulClaims = coupon.successfulClaims || 0;
  const refundCount = coupon.refundCount || 0;
  const netSuccessfulClaims = Math.max(0, successfulClaims - refundCount);
  const totalApplications = coupon.totalApplications || 0;
  const conversionRate = totalApplications > 0
    ? Number(((successfulClaims / totalApplications) * 100).toFixed(2))
    : 0;
  const totalRevenuePaise = coupon.totalRevenuePaise || 0;
  const refundedRevenuePaise = coupon.refundedRevenuePaise || 0;
  const netRevenuePaise = Math.max(0, totalRevenuePaise - refundedRevenuePaise);
  const maxClaims = coupon.maxClaims || 0;
  const remainingCapacity = maxClaims > 0 ? Math.max(0, maxClaims - successfulClaims) : null;

  return {
    ...coupon,
    netSuccessfulClaims,
    conversionRate,
    netRevenuePaise,
    remainingCapacity
  };
}

export function redemptionsToCsv(redemptions) {
  const headers = [
    "redemptionId",
    "couponCode",
    "userId",
    "userEmail",
    "appliedAt",
    "originalPricePaise",
    "discountedPricePaise",
    "razorpayPaymentId",
    "paymentStatus",
    "paymentVerifiedAt",
    "subscriptionId",
    "refundStatus",
    "renewalCount",
    "renewalRevenuePaise",
    "updatedAt"
  ];
  const escapeCsv = (val) => {
    if (val === null || val === undefined) return "";
    const str = String(val);
    if (str.includes(",") || str.includes('"') || str.includes("\n")) {
      return `"${str.replace(/"/g, '""')}"`;
    }
    return str;
  };
  const rows = [headers.join(",")];
  for (const r of redemptions) {
    rows.push([
      r.redemptionId,
      r.couponCode,
      r.userId,
      r.userEmail || "",
      r.appliedAt || "",
      r.originalPrice,
      r.discountedPrice,
      r.razorpayPaymentId || "",
      r.paymentStatus,
      r.paymentVerifiedAt || "",
      r.subscriptionId || "",
      r.refundStatus,
      r.renewalCount,
      r.renewalRevenuePaise,
      r.updatedAt || ""
    ].map(escapeCsv).join(","));
  }
  return rows.join("\n");
}
