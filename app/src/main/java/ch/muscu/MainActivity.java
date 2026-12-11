package ch.muscu;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Muscu : noter ses séries en 2 touches.
 * Écran 1 : liste des exercices avec la dernière perf.
 * Écran 2 : poids + reps pré-remplis avec la dernière fois, un gros bouton Enregistrer.
 */
public class MainActivity extends Activity {

    static final int BG = 0xFF121212;
    static final int CARD = 0xFF1E1E1E;
    static final int CARD2 = 0xFF2C2C2C;
    static final int ACCENT = 0xFF43A047;
    static final int TEXT = 0xFFFFFFFF;
    static final int SUB = 0xFFA0A0A0;
    static final int HINT = 0xFFFFC107;

    /** À partir de ce nombre de reps, l'appli propose de monter le poids. */
    static final int GOAL_REPS = 12;
    /** Nombre de séries prévues par exercice. */
    static final int SETS = 4;

    static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    static final int IN_TEXT = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES;
    static final int IN_DEC = InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL;
    static final int IN_INT = InputType.TYPE_CLASS_NUMBER;

    static class Exercise { long id; String name; double step; }
    static class Entry { long exId; double w; int r; long t; }
    interface TextCb { void on(String s); }

    final List<Exercise> exercises = new ArrayList<>();
    final List<Entry> entries = new ArrayList<>();
    SharedPreferences prefs;

    // État de l'écran exercice
    Exercise current;
    double curW;
    int curR;
    Entry lastSaved;
    TextView weightTv, repsTv, feedbackTv, setLabelTv, todayTv, prevTv;
    LinearLayout feedbackRow, historyBox;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        prefs = getSharedPreferences("muscu", MODE_PRIVATE);
        load();
        showHome();
    }

    @Override
    public void onBackPressed() {
        if (current != null) showHome();
        else super.onBackPressed();
    }

    // ===================== Données =====================

    void load() {
        exercises.clear();
        entries.clear();
        try {
            String ex = prefs.getString("exercises", null);
            if (ex == null) {
                addExercise("Machine à pecs", 2.5);
                addExercise("Machine à épaules", 2.5);
                addExercise("Élévations latérales haltères", 1);
                addExercise("Tractions", 2.5);
                addExercise("Triceps à la poulie", 2.5);
                addExercise("Machine à biceps", 2.5);
                addExercise("Presse à cuisses", 5);
                save();
            } else {
                JSONArray a = new JSONArray(ex);
                for (int i = 0; i < a.length(); i++) {
                    JSONObject o = a.getJSONObject(i);
                    Exercise e = new Exercise();
                    e.id = o.getLong("id");
                    e.name = o.getString("name");
                    e.step = o.optDouble("step", 2.5);
                    exercises.add(e);
                }
            }
            JSONArray b = new JSONArray(prefs.getString("entries", "[]"));
            for (int i = 0; i < b.length(); i++) {
                JSONObject o = b.getJSONObject(i);
                Entry en = new Entry();
                en.exId = o.getLong("e");
                en.w = o.getDouble("w");
                en.r = o.getInt("r");
                en.t = o.getLong("t");
                entries.add(en);
            }
        } catch (Exception ignored) {
        }
    }

    void save() {
        try {
            JSONArray a = new JSONArray();
            for (Exercise e : exercises) {
                JSONObject o = new JSONObject();
                o.put("id", e.id);
                o.put("name", e.name);
                o.put("step", e.step);
                a.put(o);
            }
            JSONArray b = new JSONArray();
            for (Entry en : entries) {
                JSONObject o = new JSONObject();
                o.put("e", en.exId);
                o.put("w", en.w);
                o.put("r", en.r);
                o.put("t", en.t);
                b.put(o);
            }
            prefs.edit().putString("exercises", a.toString()).putString("entries", b.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    void addExercise(String name, double step) {
        long max = 0;
        for (Exercise e : exercises) max = Math.max(max, e.id);
        Exercise e = new Exercise();
        e.id = max + 1;
        e.name = name;
        e.step = step;
        exercises.add(e);
    }

    Entry lastEntry(long exId) {
        Entry best = null;
        for (Entry en : entries) {
            if (en.exId == exId && (best == null || en.t >= best.t)) best = en;
        }
        return best;
    }

    /** Séries d'un exercice pour un jour donné, dans l'ordre. */
    List<Entry> setsOn(long exId, long day) {
        List<Entry> l = new ArrayList<>();
        for (Entry en : entries) if (en.exId == exId && dayStart(en.t) == day) l.add(en);
        l.sort((a, b) -> Long.compare(a.t, b.t));
        return l;
    }

    /** Séries de la dernière séance AVANT aujourd'hui. */
    List<Entry> prevSession(long exId) {
        long today = dayStart(System.currentTimeMillis());
        long best = -1;
        for (Entry en : entries) {
            long d = dayStart(en.t);
            if (en.exId == exId && d < today && d > best) best = d;
        }
        return best < 0 ? new ArrayList<>() : setsOn(exId, best);
    }

    /** "40 kg — 8 · 6 · 5 · 3" ou "40×8 · 42,5×6" si le poids change. */
    static String fmtSets(List<Entry> l) {
        if (l.isEmpty()) return "";
        boolean same = true;
        for (Entry en : l) if (en.w != l.get(0).w) same = false;
        StringBuilder sb = new StringBuilder();
        if (same) {
            sb.append(fmtW(l.get(0).w)).append(" — ");
            for (int i = 0; i < l.size(); i++) {
                if (i > 0) sb.append(" · ");
                sb.append(l.get(i).r);
            }
        } else {
            for (int i = 0; i < l.size(); i++) {
                if (i > 0) sb.append(" · ");
                Entry en = l.get(i);
                sb.append(en.w <= 0 ? "PDC" : fmtNum(en.w)).append("×").append(en.r);
            }
        }
        return sb.toString();
    }

    static String cap(String s) {
        return s.isEmpty() ? s : s.substring(0, 1).toUpperCase(Locale.FRENCH) + s.substring(1);
    }

    // ===================== Écran d'accueil =====================

    void showHome() {
        current = null;
        lastSaved = null;
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(BG);
        LinearLayout root = vbox();
        root.setPadding(dp(16), dp(24), dp(16), dp(32));
        sv.addView(root);

        root.addView(tv("Muscu", 30, TEXT, true));
        TextView sub = tv("Touche un exercice pour noter ta série.", 15, SUB, false);
        sub.setPadding(0, dp(4), 0, dp(18));
        root.addView(sub);

        for (Exercise e : exercises) {
            LinearLayout card = vbox();
            card.setPadding(dp(18), dp(16), dp(18), dp(16));
            card.setBackground(ripple(bg(CARD, 16)));
            card.addView(tv(e.name, 20, TEXT, true));

            List<Entry> prev = prevSession(e.id);
            List<Entry> today = setsOn(e.id, dayStart(System.currentTimeMillis()));
            String info = prev.isEmpty()
                    ? "Pas encore de séance"
                    : cap(ago(prev.get(0).t)) + " : " + fmtSets(prev);
            TextView infoTv = tv(info, 16, SUB, false);
            infoTv.setPadding(0, dp(6), 0, 0);
            card.addView(infoTv);

            if (!today.isEmpty()) {
                TextView t = tv("Aujourd'hui : " + Math.min(today.size(), SETS) + "/" + SETS
                        + (today.size() >= SETS ? " ✓" : "") + "  (" + fmtSets(today) + ")", 15, ACCENT, true);
                t.setPadding(0, dp(6), 0, 0);
                card.addView(t);
            } else if (!prev.isEmpty() && prev.get(0).r >= GOAL_REPS) {
                TextView h = tv("↑ Tu peux monter à " + fmtW(round2(prev.get(0).w + e.step)), 15, HINT, true);
                h.setPadding(0, dp(6), 0, 0);
                card.addView(h);
            }

            card.setOnClickListener(v -> showExercise(e));
            card.setOnLongClickListener(v -> {
                manage(e);
                return true;
            });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(MATCH, WRAP);
            p.bottomMargin = dp(12);
            root.addView(card, p);
        }

        Button add = btn("+ Ajouter un exercice", CARD2, 17);
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(MATCH, dp(56));
        ap.topMargin = dp(4);
        root.addView(add, ap);
        add.setOnClickListener(v -> ask("Nouvel exercice", "", IN_TEXT, s -> {
            addExercise(s, 2.5);
            save();
            showHome();
        }));

        TextView tip = tv("Appui long sur un exercice pour le renommer, changer le pas de poids ou le supprimer.", 13, SUB, false);
        tip.setPadding(0, dp(16), 0, 0);
        root.addView(tip);

        setContentView(sv);
    }

    void manage(Exercise e) {
        String[] items = {
                "Renommer",
                "Pas des boutons +/− : " + fmtNum(e.step) + " kg",
                "Supprimer"
        };
        new AlertDialog.Builder(this)
                .setTitle(e.name)
                .setItems(items, (d, which) -> {
                    if (which == 0) {
                        ask("Renommer", e.name, IN_TEXT, s -> {
                            e.name = s;
                            save();
                            showHome();
                        });
                    } else if (which == 1) {
                        ask("Pas de poids (kg)", fmtNum(e.step), IN_DEC, s -> {
                            double v = parse(s);
                            if (v > 0) {
                                e.step = v;
                                save();
                                showHome();
                            }
                        });
                    } else {
                        new AlertDialog.Builder(this)
                                .setTitle("Supprimer « " + e.name + " » ?")
                                .setMessage("Tout son historique sera effacé.")
                                .setPositiveButton("Supprimer", (d2, w2) -> {
                                    exercises.remove(e);
                                    entries.removeIf(x -> x.exId == e.id);
                                    save();
                                    showHome();
                                })
                                .setNegativeButton("Annuler", null)
                                .show();
                    }
                })
                .show();
    }

    // ===================== Écran exercice =====================

    void showExercise(Exercise e) {
        current = e;
        lastSaved = null;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(BG);
        LinearLayout root = vbox();
        root.setPadding(dp(16), dp(12), dp(16), dp(32));
        sv.addView(root);

        TextView back = tv("←  Retour", 18, SUB, false);
        back.setPadding(0, dp(10), dp(24), dp(14));
        back.setOnClickListener(v -> showHome());
        root.addView(back, new LinearLayout.LayoutParams(WRAP, WRAP));

        root.addView(tv(e.name, 26, TEXT, true));

        prevTv = tv("", 16, SUB, false);
        prevTv.setPadding(0, dp(6), 0, 0);
        root.addView(prevTv);
        todayTv = tv("", 16, ACCENT, true);
        todayTv.setPadding(0, dp(4), 0, 0);
        root.addView(todayTv);

        setLabelTv = tv("", 24, TEXT, true);
        setLabelTv.setGravity(Gravity.CENTER_HORIZONTAL);
        setLabelTv.setPadding(0, dp(18), 0, dp(10));
        root.addView(setLabelTv, new LinearLayout.LayoutParams(MATCH, WRAP));

        weightTv = valueTv();
        repsTv = valueTv();

        root.addView(stepper("POIDS", weightTv,
                v -> { curW = Math.max(0, round2(curW - e.step)); refreshEditor(); },
                v -> { curW = round2(curW + e.step); refreshEditor(); }));
        weightTv.setOnClickListener(v -> ask("Poids (kg)", fmtNum(curW), IN_DEC, s -> {
            double x = parse(s);
            if (x >= 0) { curW = round2(x); refreshEditor(); }
        }));

        root.addView(stepper("RÉPÉTITIONS JUSQU'À L'ÉCHEC", repsTv,
                v -> { curR = Math.max(1, curR - 1); refreshEditor(); },
                v -> { curR = curR + 1; refreshEditor(); }));
        repsTv.setOnClickListener(v -> ask("Répétitions", String.valueOf(curR), IN_INT, s -> {
            double x = parse(s);
            if (x >= 1) { curR = (int) x; refreshEditor(); }
        }));

        Button saveBtn = btn("✓  Enregistrer la série", ACCENT, 20);
        saveBtn.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(MATCH, dp(76));
        sp.topMargin = dp(4);
        root.addView(saveBtn, sp);
        saveBtn.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            saveSet();
        });

        feedbackRow = new LinearLayout(this);
        feedbackRow.setOrientation(LinearLayout.HORIZONTAL);
        feedbackRow.setGravity(Gravity.CENTER_VERTICAL);
        feedbackRow.setPadding(0, dp(10), 0, 0);
        feedbackRow.setVisibility(View.GONE);
        feedbackTv = tv("", 16, ACCENT, true);
        feedbackRow.addView(feedbackTv, new LinearLayout.LayoutParams(0, WRAP, 1f));
        Button undo = btn("Annuler", CARD2, 15);
        feedbackRow.addView(undo, new LinearLayout.LayoutParams(WRAP, dp(44)));
        undo.setOnClickListener(v -> undoLast());
        root.addView(feedbackRow);

        TextView tip = tv("Astuce : touche un chiffre pour le taper directement.", 13, SUB, false);
        tip.setGravity(Gravity.CENTER_HORIZONTAL);
        tip.setPadding(0, dp(12), 0, 0);
        root.addView(tip, new LinearLayout.LayoutParams(MATCH, WRAP));

        TextView histTitle = tv("Historique", 20, TEXT, true);
        histTitle.setPadding(0, dp(28), 0, dp(10));
        root.addView(histTitle);
        historyBox = vbox();
        root.addView(historyBox);

        refreshState();
        setContentView(sv);
    }

    LinearLayout stepper(String label, TextView value, View.OnClickListener minus, View.OnClickListener plus) {
        LinearLayout box = vbox();
        box.setBackground(bg(CARD, 16));
        box.setPadding(dp(12), dp(12), dp(12), dp(14));

        TextView l = tv(label, 13, SUB, true);
        l.setGravity(Gravity.CENTER_HORIZONTAL);
        box.addView(l, new LinearLayout.LayoutParams(MATCH, WRAP));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(8), 0, 0);

        Button m = btn("−", CARD2, 32);
        Button p = btn("+", CARD2, 32);
        m.setOnClickListener(minus);
        p.setOnClickListener(plus);
        row.addView(m, new LinearLayout.LayoutParams(dp(76), dp(76)));
        row.addView(value, new LinearLayout.LayoutParams(0, WRAP, 1f));
        row.addView(p, new LinearLayout.LayoutParams(dp(76), dp(76)));
        box.addView(row);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, WRAP);
        lp.bottomMargin = dp(12);
        box.setLayoutParams(lp);
        return box;
    }

    TextView valueTv() {
        TextView t = tv("", 44, TEXT, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, dp(8), 0, dp(8));
        return t;
    }

    void refreshEditor() {
        if (curW <= 0) {
            weightTv.setText("Poids du corps");
            weightTv.setTextSize(24);
        } else {
            weightTv.setText(fmtNum(curW) + " kg");
            weightTv.setTextSize(44);
        }
        repsTv.setText(String.valueOf(curR));
    }

    /** Calcule la série en cours et pré-remplit avec la même série de la dernière séance. */
    void refreshState() {
        List<Entry> today = setsOn(current.id, dayStart(System.currentTimeMillis()));
        List<Entry> prev = prevSession(current.id);
        int n = today.size() + 1; // numéro de la série à faire

        Entry ref = n <= prev.size() ? prev.get(n - 1) : null;
        Entry lastToday = today.isEmpty() ? null : today.get(today.size() - 1);

        // Poids : celui d'aujourd'hui si déjà commencé, sinon celui de la dernière séance
        if (lastToday != null) curW = lastToday.w;
        else if (!prev.isEmpty()) curW = prev.get(0).w;
        else curW = current.name.toLowerCase(Locale.ROOT).contains("traction") ? 0 : 20;

        // Reps : la même série de la dernière fois
        if (ref != null) curR = ref.r;
        else if (lastToday != null) curR = lastToday.r;
        else if (!prev.isEmpty()) curR = prev.get(prev.size() - 1).r;
        else curR = 10;

        if (prev.isEmpty()) {
            prevTv.setText("Première séance : règle le poids et les reps.");
        } else {
            prevTv.setText("Dernière fois (" + ago(prev.get(0).t) + ") : " + fmtSets(prev));
        }
        todayTv.setText(today.isEmpty() ? "" : "Aujourd'hui : " + fmtSets(today));
        todayTv.setVisibility(today.isEmpty() ? View.GONE : View.VISIBLE);

        String label = n <= SETS ? "Série " + n + " sur " + SETS : "Série " + n + " (bonus)";
        if (ref != null) label += "\nla dernière fois : " + fmtW(ref.w) + " × " + ref.r;
        if (today.size() >= SETS && n == SETS + 1) label = "✓ " + SETS + " séries faites !\n" + label;
        setLabelTv.setText(label);

        refreshEditor();
        refreshHistory();
    }

    void saveSet() {
        Entry en = new Entry();
        en.exId = current.id;
        en.w = curW;
        en.r = curR;
        en.t = System.currentTimeMillis();
        entries.add(en);
        save();
        lastSaved = en;
        int n = setsOn(current.id, dayStart(en.t)).size();
        feedbackTv.setText("✓ Série " + n + " : " + fmtW(curW) + " × " + curR);
        feedbackRow.setVisibility(View.VISIBLE);
        refreshState();
    }

    void undoLast() {
        if (lastSaved != null) {
            entries.remove(lastSaved);
            save();
            lastSaved = null;
        }
        feedbackRow.setVisibility(View.GONE);
        refreshState();
    }

    void refreshHistory() {
        historyBox.removeAllViews();
        List<Entry> mine = new ArrayList<>();
        for (Entry en : entries) if (en.exId == current.id) mine.add(en);
        mine.sort((a, b) -> Long.compare(a.t, b.t));

        if (mine.isEmpty()) {
            historyBox.addView(tv("Aucune série pour l'instant.", 15, SUB, false));
            return;
        }

        // Regroupe par jour, du plus récent au plus ancien
        LinkedHashMap<Long, List<Entry>> days = new LinkedHashMap<>();
        for (int i = mine.size() - 1; i >= 0; i--) {
            Entry en = mine.get(i);
            long d = dayStart(en.t);
            List<Entry> l = days.get(d);
            if (l == null) {
                l = new ArrayList<>();
                days.put(d, l);
            }
            l.add(0, en);
        }

        SimpleDateFormat df = new SimpleDateFormat("EEEE d MMMM", Locale.FRENCH);
        int shown = 0;
        for (Map.Entry<Long, List<Entry>> de : days.entrySet()) {
            if (shown++ >= 20) break;
            final List<Entry> sets = de.getValue();

            LinearLayout row = vbox();
            row.setBackground(ripple(bg(CARD, 12)));
            row.setPadding(dp(14), dp(12), dp(14), dp(12));

            String date = df.format(new Date(de.getKey()));
            date = cap(date);
            row.addView(tv(date + " · " + ago(de.getKey()), 14, SUB, false));

            TextView setsTv = tv(fmtSets(sets), 18, TEXT, false);
            setsTv.setPadding(0, dp(4), 0, 0);
            row.addView(setsTv);

            row.setOnLongClickListener(v -> {
                new AlertDialog.Builder(this)
                        .setTitle("Supprimer les séries de ce jour ?")
                        .setPositiveButton("Supprimer", (d, w) -> {
                            entries.removeAll(sets);
                            save();
                            refreshHistory();
                        })
                        .setNegativeButton("Annuler", null)
                        .show();
                return true;
            });

            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(MATCH, WRAP);
            p.bottomMargin = dp(8);
            historyBox.addView(row, p);
        }
        TextView hint = tv("Appui long sur un jour pour le supprimer.", 12, SUB, false);
        hint.setPadding(0, dp(4), 0, 0);
        historyBox.addView(hint);
    }

    // ===================== Utilitaires =====================

    void ask(String title, String init, int inputType, TextCb cb) {
        EditText et = new EditText(this);
        et.setInputType(inputType);
        et.setText(init);
        et.setSelectAllOnFocus(true);
        et.setTextSize(22);
        LinearLayout box = vbox();
        box.setPadding(dp(24), dp(8), dp(24), 0);
        box.addView(et, new LinearLayout.LayoutParams(MATCH, WRAP));

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(box)
                .setPositiveButton("OK", (d, which) -> {
                    String s = et.getText().toString().trim();
                    if (!s.isEmpty()) cb.on(s);
                })
                .setNegativeButton("Annuler", null)
                .create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        }
        dialog.show();
        et.requestFocus();
    }

    static double parse(String s) {
        try {
            return Double.parseDouble(s.replace(',', '.').replace(" ", ""));
        } catch (Exception e) {
            return -1;
        }
    }

    static double round2(double x) {
        return Math.round(x * 100) / 100.0;
    }

    static String fmtNum(double w) {
        DecimalFormat f = new DecimalFormat("0.##", DecimalFormatSymbols.getInstance(Locale.FRANCE));
        return f.format(w);
    }

    static String fmtW(double w) {
        return w <= 0 ? "Poids du corps" : fmtNum(w) + " kg";
    }

    static long dayStart(long t) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(t);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    static String ago(long t) {
        long d = Math.round((dayStart(System.currentTimeMillis()) - dayStart(t)) / 86400000.0);
        if (d <= 0) return "aujourd'hui";
        if (d == 1) return "hier";
        return "il y a " + d + " j";
    }

    int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    LinearLayout vbox() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    TextView tv(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    GradientDrawable bg(int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    Drawable ripple(Drawable content) {
        return new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), content, null);
    }

    Button btn(String s, int color, float sp) {
        Button b = new Button(this);
        b.setText(s);
        b.setTextSize(sp);
        b.setTextColor(TEXT);
        b.setAllCaps(false);
        b.setBackground(ripple(bg(color, 14)));
        b.setStateListAnimator(null);
        b.setMinWidth(0);
        b.setMinHeight(0);
        b.setMinimumWidth(0);
        b.setMinimumHeight(0);
        b.setPadding(dp(12), 0, dp(12), 0);
        return b;
    }
}
