package com.aucourant.nativebridge;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.provider.Telephony;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import com.facebook.react.bridge.Arguments;
import com.facebook.react.bridge.Promise;
import com.facebook.react.bridge.ReactApplicationContext;
import com.facebook.react.bridge.ReactContextBaseJavaModule;
import com.facebook.react.bridge.ReactMethod;
import com.facebook.react.bridge.ReadableArray;
import com.facebook.react.bridge.WritableArray;
import com.facebook.react.bridge.WritableMap;

import com.aucourant.parser.MomoSenders;
import com.aucourant.parser.ParsedSms;
import com.aucourant.parser.ParserRegistry;
import com.aucourant.sorting.Model;
import com.aucourant.store.AuCourantDatabase;
import com.aucourant.store.Scanner;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * SMS intake, inbox scan half (architecture.md part 1).
 *
 * Reads raw MoMo messages, and parses message bodies with the parser registry in
 * com.aucourant.parser (MTN templates, several still provisional). SmsReceiver handles messages as
 * they arrive; anything it misses is found by the next scan, since the transaction ID makes imports
 * idempotent.
 *
 * The permission prompt itself is shown from JS (PermissionsAndroid).
 */
public class SmsModule extends ReactContextBaseJavaModule {
    static final String NAME = "AuCourantSms";

    SmsModule(ReactApplicationContext context) {
        super(context);
    }

    @NonNull
    @Override
    public String getName() {
        return NAME;
    }

    @ReactMethod
    public void hasPermission(Promise promise) {
        promise.resolve(granted(getReactApplicationContext()));
    }

    /**
     * @param sinceMillis only messages at or after this time; 0 for the whole inbox
     * @return MoMo messages as an array of { id, address, body, date, sent } (epoch millis; sent is the network's time, 0 when unknown), newest first
     */
    @ReactMethod
    public void readInbox(double sinceMillis, Promise promise) {
        if (!granted(getReactApplicationContext())) {
            promise.reject("E_PERMISSION", "Message access is off.");
            return;
        }
        new Thread(() -> {
            try {
                WritableArray out = Arguments.createArray();
                Context context = getReactApplicationContext();
                String network = Scanner.network(AuCourantDatabase.get(context).dao());
                for (Model.Sms sms : readInbox(context, (long) sinceMillis, network)) {
                    WritableMap m = Arguments.createMap();
                    m.putString("id", sms.id);
                    m.putString("address", sms.address);
                    m.putString("body", sms.body);
                    m.putDouble("date", sms.date);
                    m.putDouble("sent", sms.sent);
                    out.pushMap(m);
                }
                promise.resolve(out);
            } catch (Exception e) {
                promise.reject("E_READ", "We couldn't finish reading messages.", e);
            }
        }).start();
    }

    /**
     * The inbox read shared with StoreModule's scan and SmsReceiver. Call off the main thread.
     *
     * @param network MomoSenders.MTN or MomoSenders.TELECEL: only that network's senders are read
     * @return that network's messages (MomoSenders) at or after `sinceMillis`, newest first
     */
    static List<Model.Sms> readInbox(Context context, long sinceMillis, String network) {
        Uri inbox = Telephony.Sms.Inbox.CONTENT_URI;
        String[] cols = {Telephony.Sms._ID, Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE, Telephony.Sms.DATE_SENT};
        String where = Telephony.Sms.DATE + " >= ?";
        String[] args = {String.valueOf(sinceMillis)};
        List<Model.Sms> out = new ArrayList<>();
        try (Cursor c = context.getContentResolver().query(inbox, cols, where, args, Telephony.Sms.DATE + " DESC")) {
            if (c != null) {
                while (c.moveToNext()) {
                    String address = c.getString(1);
                    if (!MomoSenders.matches(network, address)) continue;
                    Model.Sms sms = new Model.Sms();
                    sms.id = c.getString(0);
                    sms.address = address;
                    sms.body = c.getString(2);
                    sms.date = c.getLong(3);
                    sms.sent = c.getLong(4);
                    out.add(sms);
                }
            }
        }
        return out;
    }

    /** The text of every inbox message from a sender earlier builds read and this one does not (Telecel Cash). Call off the main thread. */
    static Set<String> formerSenderBodies(Context context) {
        String[] cols = {Telephony.Sms.ADDRESS, Telephony.Sms.BODY};
        Set<String> out = new HashSet<>();
        try (Cursor c = context.getContentResolver().query(Telephony.Sms.Inbox.CONTENT_URI, cols, null, null, null)) {
            if (c != null) {
                while (c.moveToNext()) {
                    String body = c.getString(1);
                    if (body != null && MomoSenders.formerlyRead(c.getString(0))) out.add(body);
                }
            }
        }
        return out;
    }

    /** What the parser read, in the field names the sorter and the screens use (same as toMap). */
    static Model.Parsed parsedOf(ParsedSms p) {
        Model.Parsed m = new Model.Parsed();
        m.type = p.type.name();
        m.direction = p.type.direction.name();
        m.status = p.status.name();
        m.amount = p.amount;
        m.fee = p.fee;
        m.tax = p.tax;
        m.balance = p.balance;
        m.counterpartyName = p.counterpartyName;
        m.counterpartyNumber = p.counterpartyNumber;
        m.merchant = p.merchant;
        m.rawReference = p.rawReference;
        m.reference = p.reference;
        m.referenceKind = p.referenceKind.name();
        m.txId = p.txId;
        m.raw = p.raw;
        return m;
    }

    /**
     * Parses message bodies with the chosen network's templates. Nothing is stored.
     *
     * @return one map per body: type, direction, status, amount, fee, tax, balance,
     *         counterpartyName, counterpartyNumber, merchant, rawReference, reference,
     *         referenceKind, txId, raw. Missing values are null.
     */
    @ReactMethod
    // Developer tool only: it gets bodies without senders, so it reads with the chosen network's templates.
    public void parseMessages(ReadableArray bodies, Promise promise) {
        String network = Scanner.network(AuCourantDatabase.get(getReactApplicationContext()).dao());
        WritableArray out = Arguments.createArray();
        for (int i = 0; i < bodies.size(); i++) {
            out.pushMap(toMap(ParserRegistry.forNetwork(network).parse(bodies.getString(i))));
        }
        promise.resolve(out);
    }

    private static WritableMap toMap(ParsedSms p) {
        WritableMap m = Arguments.createMap();
        m.putString("type", p.type.name());
        m.putString("direction", p.type.direction.name());
        m.putString("status", p.status.name());
        putNumber(m, "amount", p.amount);
        putNumber(m, "fee", p.fee);
        putNumber(m, "tax", p.tax);
        putNumber(m, "balance", p.balance);
        m.putString("counterpartyName", p.counterpartyName);
        m.putString("counterpartyNumber", p.counterpartyNumber);
        m.putString("merchant", p.merchant);
        m.putString("rawReference", p.rawReference);
        m.putString("reference", p.reference);
        m.putString("referenceKind", p.referenceKind.name());
        m.putString("txId", p.txId);
        m.putString("raw", p.raw);
        return m;
    }

    private static void putNumber(WritableMap m, String key, Double v) {
        if (v == null) m.putNull(key);
        else m.putDouble(key, v);
    }

    static boolean granted(Context context) {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS)
                == PackageManager.PERMISSION_GRANTED;
    }
}
