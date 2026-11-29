"use strict";

const {createHash} = require("node:crypto");
const {initializeApp} = require("firebase-admin/app");
const {getFirestore, Timestamp} = require("firebase-admin/firestore");
const {getMessaging} = require("firebase-admin/messaging");
const {onCall, HttpsError} = require("firebase-functions/v2/https");
const {onMessagePublished} = require("firebase-functions/v2/pubsub");

initializeApp();
const db = getFirestore();
const hash = value => createHash("sha256").update(value).digest("hex");
const registrations = email => db.collection("francaGmailMailboxes")
    .doc(hash(email.trim().toLowerCase())).collection("devices");

exports.francaGmailDevice = onCall({region: "us-central1", maxInstances: 3}, async request => {
    const claims = request.auth?.token;
    if (!claims?.email_verified || claims.firebase?.sign_in_provider !== "google.com") {
        throw new HttpsError("unauthenticated", "Se requiere una cuenta Google verificada.");
    }
    const {token, session, remove} = request.data ?? {};
    if (typeof token !== "string" || token.length < 20 || token.length > 4096 ||
        typeof session !== "string" || !/^\d{1,19}$/.test(session)) {
        throw new HttpsError("invalid-argument", "Registro de dispositivo inválido.");
    }
    const ref = registrations(claims.email).doc(hash(token));
    if (remove === true) {
        await db.runTransaction(async tx => {
            if ((await tx.get(ref)).get("session") === session) tx.delete(ref);
        });
    } else {
        await ref.set({token, session, expires: Timestamp.fromMillis(Date.now() + 7 * 86400000)});
    }
    return {ok: true};
});

exports.francaGmailEvent = onMessagePublished({
    topic: "franca-gmail-events", region: "us-central1", retry: true, maxInstances: 5
}, async event => {
    const notice = event.data.message.json;
    if (typeof notice?.emailAddress !== "string" || !/^\d+$/.test(String(notice.historyId))) return;
    const devices = await registrations(notice.emailAddress)
        .where("expires", ">", Timestamp.now()).get();
    await Promise.all(devices.docs.map(async doc => {
        const {token, session} = doc.data();
        try {
            await getMessaging().send({token, data: {
                kind: "bcp_gmail", session, history: String(notice.historyId)
            }, android: {priority: "normal", collapseKey: "franca-gmail", ttl: 3600000}});
        } catch (error) {
            if (error.code !== "messaging/registration-token-not-registered") throw error;
            await db.runTransaction(async tx => {
                const latest = await tx.get(doc.ref);
                if (latest.exists && latest.updateTime.isEqual(doc.updateTime)) tx.delete(doc.ref);
            });
        }
    }));
});
