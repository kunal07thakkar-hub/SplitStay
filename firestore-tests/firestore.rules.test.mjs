import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import {
    before,
    after,
    beforeEach,
    describe,
    it
} from "node:test";
import assert from "node:assert/strict";

import {
    initializeTestEnvironment,
    assertSucceeds,
    assertFails
} from "@firebase/rules-unit-testing";

import {
    doc,
    setDoc,
    getDoc,
    writeBatch,
    serverTimestamp,
    Timestamp,
    deleteField
} from "firebase/firestore";

const PROJECT_ID = "demo-splitstay";

const STUDENT_ID = "student-1";
const OTHER_STUDENT_ID = "student-2";
const OWNER_ID = "owner-1";

const BOOKING_ID = "booking-1";
const PROPERTY_ID = "property-1";
const ROOM_ID = "room-1";
const BED_ID = "bed-1";
const ATTEMPT_ID = "token-attempt-1";

const bookingPath = `bookings/${BOOKING_ID}`;
const bedPath =
    `properties/${PROPERTY_ID}/rooms/${ROOM_ID}/beds/${BED_ID}`;
const attemptPath =
    `${bookingPath}/paymentAttempts/${ATTEMPT_ID}`;

let testEnv;

const rulesPath = resolve(
    process.cwd(),
    "..",
    "firestore.rules"
);

const rules = readFileSync(rulesPath, "utf8");

function studentContext(uid = STUDENT_ID) {
    return testEnv.authenticatedContext(uid, {
        email_verified: true
    });
}

function ownerContext() {
    return testEnv.authenticatedContext(OWNER_ID, {
        email_verified: true
    });
}

function futureDate(days = 10) {
    return Timestamp.fromDate(
        new Date(Date.now() + days * 24 * 60 * 60 * 1000)
    );
}

function pastDate() {
    return Timestamp.fromDate(
        new Date(Date.now() - 60 * 1000)
    );
}

async function seedBed(
    context,
    status = "LOCKED",
    activeBookingId = BOOKING_ID
) {
    const db = context.firestore();
    await setDoc(doc(db, bedPath), {
        ownerUid: OWNER_ID,
        status,
        activeBookingId,
        ...(status === "LOCKED"
            ? { lockedByStudentId: STUDENT_ID }
            : {}),
        expectedAvailableDate: "",
        expectedAvailableAt: null,
        updatedAt: Timestamp.now()
    });
}

async function seedScenario({
    bookingStatus = "PENDING",
    tokenPaymentStatus = "PENDING",
    attemptStatus = "NONE",
    bedStatus = "LOCKED",
    moveInDateAt = futureDate(),
    retryCount = 0
} = {}) {
    await testEnv.withSecurityRulesDisabled(async (context) => {
        const db = context.firestore();

        await setDoc(doc(db, `users/${STUDENT_ID}`), {
            uid: STUDENT_ID,
            role: "STUDENT",
            accountStatus: "ACTIVE"
        });

        await setDoc(doc(db, `users/${OTHER_STUDENT_ID}`), {
            uid: OTHER_STUDENT_ID,
            role: "STUDENT",
            accountStatus: "ACTIVE"
        });

        await setDoc(doc(db, `users/${OWNER_ID}`), {
            uid: OWNER_ID,
            role: "OWNER",
            accountStatus: "APPROVED"
        });

        await setDoc(doc(db, bedPath), {
            ownerUid: OWNER_ID,
            status: bedStatus,
            activeBookingId: BOOKING_ID,
            ...(bedStatus === "LOCKED"
                ? { lockedByStudentId: STUDENT_ID }
                : {}),
            expectedAvailableDate: "",
            expectedAvailableAt: null,
            updatedAt: Timestamp.now()
        });

        await setDoc(doc(db, bookingPath), {
            studentId: STUDENT_ID,
            ownerId: OWNER_ID,
            propertyId: PROPERTY_ID,
            roomId: ROOM_ID,
            bedId: BED_ID,

            status: bookingStatus,
            ownerDecisionStatus: "APPROVED",

            tokenAmount: 1000,
            tokenPaymentStatus,
            tokenPaymentAttemptStatus: attemptStatus,
            tokenPaymentRetryCount: retryCount,
            tokenPaymentRetryDeadline:
                retryCount === 1
                    ? Timestamp.fromDate(
                        new Date(Date.now() + 15 * 60 * 1000)
                    )
                    : null,
            lastPaymentAttemptId:
                attemptStatus === "NONE" ? "" : ATTEMPT_ID,

            tokenPaidAt:
                tokenPaymentStatus === "VERIFIED"
                    ? Timestamp.now()
                    : null,

            moveInDateAt,
            updatedAt: Timestamp.now(),

            actualVacatedDate: "",
            moveOutRequestStatus: "NONE",
            requestedMoveOutDate: "",
            approvedMoveOutDate: "",
            bedAvailableFrom: "",
            bedAvailableAt: null
        });

        if (attemptStatus !== "NONE") {
            await setDoc(doc(db, attemptPath), {
                attemptId: ATTEMPT_ID,
                bookingId: BOOKING_ID,
                studentId: STUDENT_ID,
                ownerId: OWNER_ID,
                amount: 1000,
                utr: "ABC123456789",
                proofImageUrl: null,
                status: attemptStatus,
                submittedAt: Timestamp.now(),
                verifiedAt:
                    attemptStatus === "SUBMITTED"
                        ? null
                        : Timestamp.now(),
                verifiedBy:
                    attemptStatus === "SUBMITTED"
                        ? null
                        : OWNER_ID,
                rejectionReason:
                    attemptStatus === "REJECTED"
                        ? "Payment details could not be verified"
                        : null
            });
        }
    });
}

async function studentBookingOnlyCancellation(uid = STUDENT_ID) {
    const db = studentContext(uid).firestore();
    const batch = writeBatch(db);

    batch.update(doc(db, bookingPath), {
        status: "CANCELLED",
        updatedAt: serverTimestamp()
    });

    await batch.commit();
}

async function studentBedOnlyRelease(uid = STUDENT_ID) {
    const db = studentContext(uid).firestore();
    const batch = writeBatch(db);

    batch.update(doc(db, bedPath), {
        status: "AVAILABLE",
        activeBookingId: deleteField(),
        lockedByStudentId: deleteField(),
        expectedAvailableDate: "",
        expectedAvailableAt: null,
        updatedAt: serverTimestamp()
    });

    await batch.commit();
}

async function readBookingAndBed() {
    let result;

    await testEnv.withSecurityRulesDisabled(async (context) => {
        const db = context.firestore();
        const [bookingSnapshot, bedSnapshot] = await Promise.all([
            getDoc(doc(db, bookingPath)),
            getDoc(doc(db, bedPath))
        ]);

        result = {
            booking: bookingSnapshot.exists()
                ? bookingSnapshot.data()
                : null,
            bed: bedSnapshot.exists()
                ? bedSnapshot.data()
                : null
        };
    });

    return result;
}

async function ownerVerifiesTokenPayment() {
    const db = ownerContext().firestore();
    const batch = writeBatch(db);

    batch.update(doc(db, bookingPath), {
        status: "APPROVED",
        tokenPaymentStatus: "VERIFIED",
        tokenPaymentAttemptStatus: "VERIFIED",
        tokenPaymentRetryDeadline: null,
        tokenPaidAt: serverTimestamp(),
        updatedAt: serverTimestamp()
    });

    batch.update(doc(db, attemptPath), {
        status: "VERIFIED",
        verifiedAt: serverTimestamp(),
        verifiedBy: OWNER_ID,
        rejectionReason: null
    });

    batch.update(doc(db, bedPath), {
        status: "OCCUPIED",
        updatedAt: serverTimestamp()
    });

    await batch.commit();
}

async function ownerRejectsTokenPayment() {
    const db = ownerContext().firestore();
    const batch = writeBatch(db);

    batch.update(doc(db, bookingPath), {
        status: "PENDING",
        tokenPaymentStatus: "PENDING",
        tokenPaymentAttemptStatus: "REJECTED",
        tokenPaymentRetryCount: 1,
        tokenPaymentRetryDeadline: Timestamp.fromDate(
            new Date(Date.now() + 15 * 60 * 1000)
        ),
        updatedAt: serverTimestamp()
    });

    batch.update(doc(db, attemptPath), {
        status: "REJECTED",
        verifiedAt: serverTimestamp(),
        verifiedBy: OWNER_ID,
        rejectionReason: "Incorrect payment details"
    });

    await batch.commit();
}

before(async () => {
    testEnv = await initializeTestEnvironment({
        projectId: PROJECT_ID,
        firestore: {
            host: "127.0.0.1",
            port: 8080,
            rules
        }
    });
});

beforeEach(async () => {
    await testEnv.clearFirestore();
});

after(async () => {
    await testEnv.cleanup();
});


describe("SplitStay account registration security", () => {
    it("allows an owner to create a pending-KYC profile and public profile", async () => {
        const email = "owner-registration@example.com";
        const db = testEnv.authenticatedContext("new-owner", {
            email,
            email_verified: true
        }).firestore();

        const batch = writeBatch(db);
        batch.set(doc(db, "users/new-owner"), {
            uid: "new-owner",
            email,
            fullName: "New Owner",
            phoneNumber: "9999999999",
            role: "OWNER",
            accountStatus: "PENDING_KYC",
            propertyName: "Example PG"
        });
        batch.set(doc(db, "publicProfiles/new-owner"), {
            uid: "new-owner",
            fullName: "New Owner",
            role: "OWNER"
        });

        await assertSucceeds(batch.commit());
    });

    it("denies an owner from self-assigning approved status during registration", async () => {
        const email = "self-approved@example.com";
        const db = testEnv.authenticatedContext("self-approved-owner", {
            email,
            email_verified: true
        }).firestore();

        await assertFails(setDoc(doc(db, "users/self-approved-owner"), {
            uid: "self-approved-owner",
            email,
            fullName: "Unapproved Owner",
            phoneNumber: "9999999999",
            role: "OWNER",
            accountStatus: "APPROVED",
            propertyName: ""
        }));
    });

    it("allows a student to register only with active status", async () => {
        const email = "new-student@example.com";
        const db = testEnv.authenticatedContext("new-student", {
            email,
            email_verified: true
        }).firestore();

        await assertSucceeds(setDoc(doc(db, "users/new-student"), {
            uid: "new-student",
            email,
            fullName: "New Student",
            phoneNumber: "9999999999",
            role: "STUDENT",
            accountStatus: "ACTIVE",
            propertyName: ""
        }));
    });

    it("denies a student from registering with owner-pending status", async () => {
        const email = "invalid-student@example.com";
        const db = testEnv.authenticatedContext("invalid-student", {
            email,
            email_verified: true
        }).firestore();

        await assertFails(setDoc(doc(db, "users/invalid-student"), {
            uid: "invalid-student",
            email,
            fullName: "Invalid Student",
            phoneNumber: "9999999999",
            role: "STUDENT",
            accountStatus: "PENDING_KYC",
            propertyName: ""
        }));
    });
});

describe("SplitStay two-step booking cancellation security", () => {
    it("denies booking cancellation while token payment is submitted", async () => {
        await seedScenario({
            attemptStatus: "SUBMITTED",
            tokenPaymentStatus: "PENDING"
        });

        await assertFails(studentBookingOnlyCancellation());
    });

    it("allows booking cancellation after token rejection without releasing the bed yet", async () => {
        await seedScenario({
            attemptStatus: "REJECTED",
            tokenPaymentStatus: "PENDING",
            retryCount: 1
        });

        await assertSucceeds(studentBookingOnlyCancellation());

        const { booking, bed } = await readBookingAndBed();
        assert.equal(booking.status, "CANCELLED");
        assert.equal(bed.status, "LOCKED");
        assert.equal(bed.activeBookingId, BOOKING_ID);
    });

    it("allows bed release as a separate operation after cancellation", async () => {
        await seedScenario({
            attemptStatus: "REJECTED",
            tokenPaymentStatus: "PENDING",
            retryCount: 1
        });

        await assertSucceeds(studentBookingOnlyCancellation());
        await assertSucceeds(studentBedOnlyRelease());

        const { booking, bed } = await readBookingAndBed();
        assert.equal(booking.status, "CANCELLED");
        assert.equal(bed.status, "AVAILABLE");
        assert.equal("activeBookingId" in bed, false);
        assert.equal("lockedByStudentId" in bed, false);
    });

    it("denies bed release before the booking has been cancelled", async () => {
        await seedScenario();

        await assertFails(studentBedOnlyRelease());

        const { booking, bed } = await readBookingAndBed();
        assert.equal(booking.status, "PENDING");
        assert.equal(bed.status, "LOCKED");
        assert.equal(bed.activeBookingId, BOOKING_ID);
    });

    it("denies cancellation and bed release by a different student", async () => {
        await seedScenario();

        await assertFails(
            studentBookingOnlyCancellation(OTHER_STUDENT_ID)
        );
        await assertFails(
            studentBedOnlyRelease(OTHER_STUDENT_ID)
        );

        const { booking, bed } = await readBookingAndBed();
        assert.equal(booking.status, "PENDING");
        assert.equal(bed.status, "LOCKED");
    });

    it("allows cancellation and separate release after token verification", async () => {
        await seedScenario({
            bookingStatus: "APPROVED",
            tokenPaymentStatus: "VERIFIED",
            attemptStatus: "VERIFIED",
            bedStatus: "OCCUPIED"
        });

        await assertSucceeds(studentBookingOnlyCancellation());
        await assertSucceeds(studentBedOnlyRelease());

        const { booking, bed } = await readBookingAndBed();
        assert.equal(booking.status, "CANCELLED");
        assert.equal(booking.tokenPaymentStatus, "VERIFIED");
        assert.equal(booking.tokenPaymentAttemptStatus, "VERIFIED");
        assert.equal(bed.status, "AVAILABLE");
    });

    it("denies cancellation when the move-in date has passed", async () => {
        await seedScenario({
            moveInDateAt: pastDate()
        });

        await assertFails(studentBookingOnlyCancellation());

        const { booking, bed } = await readBookingAndBed();
        assert.equal(booking.status, "PENDING");
        assert.equal(bed.status, "LOCKED");
    });

    it("can retry bed release after the first release attempt fails", async () => {
        await seedScenario({
            attemptStatus: "REJECTED",
            tokenPaymentStatus: "PENDING",
            retryCount: 1
        });

        await assertSucceeds(studentBookingOnlyCancellation());

        // Simulate a failed release caused by a stale bed-to-booking link.
        // The bed exists, but it points at a different booking, so the rules
        // must deny release without throwing a missing-resource evaluation error.
        await testEnv.withSecurityRulesDisabled(async (context) => {
            await seedBed(context, "LOCKED", "different-booking");
        });

        await assertFails(studentBedOnlyRelease());

        // Restore the correct link and retry the same two-step release.
        await testEnv.withSecurityRulesDisabled(async (context) => {
            await seedBed(context, "LOCKED", BOOKING_ID);
        });

        await assertSucceeds(studentBedOnlyRelease());

        const { booking, bed } = await readBookingAndBed();
        assert.equal(booking.status, "CANCELLED");
        assert.equal(bed.status, "AVAILABLE");
        assert.equal("activeBookingId" in bed, false);
    });

    it("allows the owner to verify a submitted token payment", async () => {
        await seedScenario({
            attemptStatus: "SUBMITTED",
            tokenPaymentStatus: "PENDING"
        });

        await assertSucceeds(ownerVerifiesTokenPayment());
    });

    it("allows the owner to reject a submitted token payment", async () => {
        await seedScenario({
            attemptStatus: "SUBMITTED",
            tokenPaymentStatus: "PENDING"
        });

        await assertSucceeds(ownerRejectsTokenPayment());
    });
});
