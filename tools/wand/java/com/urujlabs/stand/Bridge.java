package com.urujlabs.stand;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import java.util.ArrayList;

/** Answers as LinkWand and Sidekick do. Two more calls are for the test alone: how to behave, and what has come so far. */
public class Bridge extends ContentProvider {
    private static final ArrayList<String> got = new ArrayList<>(); private static String mode = "";
    @Override public boolean onCreate() { return true; }
    @Override public synchronized Bundle call(String what, String arg, Bundle b) {
        if (!"com.urujlabs.thumbolt".equals(getCallingPackage())) throw new SecurityException("only the keyboard");
        Bundle a = new Bundle();
        if (what.equals("mode")) { mode = arg; return a; }
        if (what.equals("got")) { a.putStringArrayList("got", new ArrayList<>(got)); return a; }
        if (mode.equals("shut")) throw new SecurityException("switched off");
        if (mode.equals("breaks")) throw new IllegalStateException("something went wrong");
        if (what.equals("copied")) { boolean ok = mode.isEmpty(); if (ok) got.add(b.getString("text")); a.putBoolean("sent", ok); }
        if (what.equals("there")) { a.putBoolean("there", !mode.equals("alone")); a.putString("name", mode.equals("alone") ? null : "Test PC"); }
        return a;
    }
    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
    @Override public String getType(Uri u) { return null; }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
