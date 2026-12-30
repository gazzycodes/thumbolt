package com.urujlabs.thumbolt;

import android.app.PendingIntent;
import android.app.assist.AssistStructure;
import android.app.slice.Slice;
import android.app.slice.SliceSpec;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.CancellationSignal;
import android.service.autofill.*;
import android.view.autofill.AutofillId;
import android.view.autofill.AutofillValue;
import android.widget.RemoteViews;
import android.widget.inline.InlinePresentationSpec;
import java.util.Collections;
import java.util.List;

/** Stands in for a password manager: it knows one made-up login and offers it the way the real ones do. */
public class Filler extends AutofillService {
    private AutofillId user, word;
    private void look(AssistStructure.ViewNode n) {
        String[] h = n.getAutofillHints(); if (h != null) for (String x : h) { if (x.equals("username")) user = n.getAutofillId(); if (x.equals("password")) word = n.getAutofillId(); }
        for (int i = 0; i < n.getChildCount(); i++) look(n.getChildAt(i));
    }
    @Override public void onFillRequest(FillRequest r, CancellationSignal c, FillCallback back) {
        user = null; word = null; AssistStructure s = r.getFillContexts().get(r.getFillContexts().size() - 1).getStructure(); for (int i = 0; i < s.getWindowNodeCount(); i++) look(s.getWindowNodeAt(i).getRootViewNode());
        android.util.Log.i("E2E", "filler asked, user=" + user + " word=" + word + " inline=" + (Build.VERSION.SDK_INT >= 30 && r.getInlineSuggestionsRequest() != null));
        if (user == null || word == null) { back.onSuccess(null); return; }
        RemoteViews v = new RemoteViews(getPackageName(), android.R.layout.simple_list_item_1); v.setTextViewText(android.R.id.text1, "asha@mail.test"); Dataset.Builder d = new Dataset.Builder(v); InlinePresentation in = null;
        if (Build.VERSION.SDK_INT >= 30 && r.getInlineSuggestionsRequest() != null) { List<InlinePresentationSpec> l = r.getInlineSuggestionsRequest().getInlinePresentationSpecs(); if (!l.isEmpty()) in = chip("asha@mail.test", l.get(0)); }
        put(d, user, "asha@mail.test", v, in); put(d, word, "madeUp7Pass", v, in); back.onSuccess(new FillResponse.Builder().addDataset(d.build()).build());
    }
    private void put(Dataset.Builder d, AutofillId id, String t, RemoteViews v, InlinePresentation in) { if (in != null) d.setValue(id, AutofillValue.forText(t), v, in); else d.setValue(id, AutofillValue.forText(t), v); }
    /** The form every password manager's suggestion has, first version. */
    private InlinePresentation chip(String t, InlinePresentationSpec p) {
        Slice.Builder b = new Slice.Builder(Uri.parse("inline.slice"), new SliceSpec("androidx.autofill.inline.ui.version:v1", 1)); PendingIntent i = PendingIntent.getActivity(this, 0, new Intent(this, OtherActivity.class), PendingIntent.FLAG_IMMUTABLE);
        b.addText(t, null, Collections.singletonList("inline_title")); b.addAction(i, new Slice.Builder(b).addHints(Collections.singletonList("inline_attribution")).build(), null); return new InlinePresentation(b.build(), p, false);
    }
    @Override public void onSaveRequest(SaveRequest r, SaveCallback back) { back.onSuccess(); }
}
