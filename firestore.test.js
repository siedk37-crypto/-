const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validReportPayload(userId, overrides = {}) {
  const past = new Date(Date.now() - 5000);
  return {
    userId,
    query: "ما رأي الجمهور في السيارات الكهربائية في مصر؟",
    queryMode: "QUESTION",
    sourceMode: "USER_COMMENTS",
    countries: ["مصر", "السعودية"],
    summary: "نقاش متوازن يبرز الحماس للتوفير مقابل القلق من البنية التحتية للشحن.",
    contentSummary: "المادة تشرح واقع السيارات الكهربائية وتكلفة تشغيلها.",
    contentTopics: ["مدى القيادة", "تكلفة الشحن"],
    contentKeyPoints: ["البنية التحتية تؤثر في الاستخدام", "تكلفة التشغيل تختلف حسب المنطقة"],
    contentBasis: "تمت قراءة نص المقال الأصلي؛ لا يوجد تفريغ فيديو.",
    sentimentPositive: 46,
    sentimentNeutral: 24,
    sentimentNegative: 30,
    confidenceScore: 78,
    sampleCountLabel: "32 تعليقاً مدخلاً",
    intents: [
      {
        type: "سؤال يحتاج إجابة",
        description: "تساؤلات متكررة عن أماكن محطات الشحن وتكلفة الصيانة.",
        count: 9,
        priority: "HIGH",
        recommendation: "إعداد دليل عملي محدث لمحطات الشحن وتكاليف الاستخدام.",
        evidenceQuotes: ["هل في محطات شحن كفاية في طريق السفر؟"],
      },
    ],
    proArguments: ["انخفاض تكلفة الوقود والصيانة الدورية"],
    conArguments: ["نقص محطات الشحن خارج المدن الكبرى"],
    unansweredQuestions: ["ما هو العمر الفعلي للبطارية في حرارة الصيف؟"],
    unexpectedInsights: ["اهتمام مفاجئ بسوق السيارات الكهربائية المستعملة"],
    expandedKeywords: ["السيارات الكهربائية", "محطات الشحن", "البطارية"],
    countryComparisons: [
      {
        country: "مصر",
        tone: "حذر وعملي",
        localConcerns: "أسعار الجمارك وانتشار محطات الشحن",
        dialectNote: "استخدام العامية المصرية والساخرة أحياناً",
        priorities: "السعر الإجمالي وتكلفة التشغيل",
      },
    ],
    dialectAndSarcasmNote: "رُصدت تعليقات عامية مصرية تتضمن سخرية خفيفة من انقطاع الكهرباء.",
    limitations: "العينة محدودة بالتعليقات المدخلة ولا تمثل استطلاع رأي إحصائياً.",
    sourceNotes: "تحليل مباشر لنصوص مدخلة من المستخدم.",
    chatMessages: [],
    pinned: false,
    createdAt: past,
    updatedAt: past,
    ...overrides,
  };
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated user cannot read or write any reports", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("reports").get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("reports")
      .doc("rep_1")
      .set(validReportPayload(ALICE_UID))
  );
});

test("Owner can create, list, get, update allowed fields, and delete own report", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const reportRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("reports")
    .doc("rep_1");

  // Create valid payload matching Kotlin repository (no @DocumentId id field)
  await assertSucceeds(reportRef.set(validReportPayload(ALICE_UID)));

  // List matches client query without existing() filter errors
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("reports")
      .orderBy("updatedAt", "desc")
      .get()
  );

  // Get single report
  await assertSucceeds(reportRef.get());

  // Partial update allowed: pinned, chatMessages, updatedAt
  await assertSucceeds(
    reportRef.update({
      pinned: true,
      chatMessages: [
        { role: "user", text: "إيه أكتر نية ظهرت؟" },
        { role: "model", text: "الأكثر ظهوراً: سؤال يحتاج إجابة." },
      ],
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Delete own report
  await assertSucceeds(reportRef.delete());
});

test("Rejects @DocumentId id field, ghost field, future timestamp, and invalid mode", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const reports = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("reports");

  await assertFails(
    reports.doc("rep_id").set(validReportPayload(ALICE_UID, { id: "rep_id" }))
  );
  await assertFails(
    reports
      .doc("rep_ghost")
      .set(validReportPayload(ALICE_UID, { isVerified: true }))
  );
  await assertFails(
    reports
      .doc("rep_future")
      .set(
        validReportPayload(ALICE_UID, {
          updatedAt: new Date(Date.now() + 60000),
        })
      )
  );
  await assertFails(
    reports
      .doc("rep_mode")
      .set(validReportPayload(ALICE_UID, { queryMode: "INVALID" }))
  );
  await assertFails(
    reports
      .doc("rep_pct")
      .set(validReportPayload(ALICE_UID, { sentimentPositive: 150 }))
  );
});


test("Rejects invalid original-content analysis fields", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const reports = aliceDb.collection("users").doc(ALICE_UID).collection("reports");

  await assertFails(
    reports.doc("rep_content_type").set(
      validReportPayload(ALICE_UID, { contentSummary: 42 })
    )
  );
  await assertFails(
    reports.doc("rep_content_topics").set(
      validReportPayload(ALICE_UID, { contentTopics: "not-a-list" })
    )
  );
  await assertFails(
    reports.doc("rep_content_limit").set(
      validReportPayload(ALICE_UID, { contentKeyPoints: Array(13).fill("نقطة") })
    )
  );
});

test("Cross-user isolation denies Bob reading, updating, or deleting Alice's report", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx
      .firestore()
      .collection("users")
      .doc(ALICE_UID)
      .collection("reports")
      .doc("rep_alice")
      .set(validReportPayload(ALICE_UID));
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const aliceRef = bobDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("reports")
    .doc("rep_alice");

  await assertFails(aliceRef.get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("reports").get()
  );
  await assertFails(aliceRef.update({ pinned: true }));
  await assertFails(aliceRef.delete());
});

test("Immutable fields and disallowed update keys are rejected", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const reportRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("reports")
    .doc("rep_imm");

  await assertSucceeds(reportRef.set(validReportPayload(ALICE_UID)));

  // Reject mutating summary (not in update allowlist)
  await assertFails(
    reportRef.update({
      summary: "tampered",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject mutating createdAt
  await assertFails(
    reportRef.update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject spoofing userId
  await assertFails(
    reportRef.update({
      userId: BOB_UID,
      updatedAt: new Date(Date.now() - 500),
    })
  );
});
