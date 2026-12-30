package com.ymplayer.mobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

/** tvOS-style grouped settings list. */
public class SettingsActivity extends Activity {
    static final String[] HOME_PREVIEW = {"Off", "On (muted)", "On with sound"};
    static final String[] SUB_SIZES = {"Small", "Medium", "Large", "Extra Large"};

    private Prefs prefs;
    private LinearLayout list;
    private TextView statusValue;

    interface Action { void run(TextView value); }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        Ui.edgeToEdge(this);
        prefs = new Prefs(this);

        ScrollView scroll = new ScrollView(this);
        Ambient.install(this, Ambient.SETTINGS);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(Ui.dp(this, 6), Ui.statusBar(this) + Ui.dp(this, 6), Ui.dp(this, 16), Ui.dp(this, 4));
        Icon back = new Icon(this, Icon.Kind.BACK, Ui.TEXT);
        int bp = Ui.dp(this, 10);
        back.setPadding(bp, bp, bp, bp);
        Ui.ripple(back, null, 22);
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { finish(); }
        });
        head.addView(back, new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)));
        TextView ht = Ui.title(this, "Settings", 26);
        ht.setPadding(Ui.dp(this, 4), 0, 0, 0);
        head.addView(ht);
        col.addView(head);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setClipChildren(false);
        list.setClipToPadding(false);
        col.setClipChildren(false);
        scroll.setClipChildren(false);
        int side = Ui.dp(this, 16);
        list.setPadding(side, 0, side, 0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.CENTER_HORIZONTAL;
        lp.bottomMargin = Ui.dp(this, 40);
        col.addView(list, lp);
        scroll.addView(col);
        android.widget.FrameLayout page = new android.widget.FrameLayout(this);
        page.addView(scroll, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        Ui.statusShade(scroll, page);
        setContentView(page);
        build();
        loadStatus();
    }

    private TextView syncValue;

    private void build() {
        list.removeAllViews();
        section("Accounts");
        final Prefs.Account cur = prefs.current();
        for (final Prefs.Account a : prefs.accounts()) {
            boolean isCur = cur != null && cur.id.equals(a.id);
            row(a.label(), isCur ? "✓  In use" : "Switch", isCur ? null : new Action() {
                public void run(TextView v) { switchTo(a.id); }
            });
        }
        statusValue = row("Subscription", "Checking…", null);
        row("Add Account", "", new Action() {
            public void run(TextView v) {
                startActivity(new Intent(SettingsActivity.this, LoginActivity.class).putExtra("add", true));
            }
        });
        row("Edit This Account", "", new Action() {
            public void run(TextView v) {
                startActivity(new Intent(SettingsActivity.this, LoginActivity.class).putExtra("switch", true));
            }
        });
        if (cur != null) {
            row("Remove This Account", "", new Action() {
                public void run(TextView v) { confirmRemove(cur); }
            });
        }

        section("Sync");
        row("Sync With Your Other Devices", prefs.syncEnabled() ? "On" : "Off", new Action() {
            public void run(TextView v) {
                prefs.setSyncEnabled(!prefs.syncEnabled());
                v.setText(prefs.syncEnabled() ? "On" : "Off");
                if (syncValue != null) syncValue.setText(Sync.label(SettingsActivity.this));
                if (prefs.syncEnabled()) Sync.soon(300);
            }
        });
        syncValue = row("Sync Now", Sync.label(this), new Action() {
            public void run(final TextView v) {
                if (!Sync.configured() || !prefs.syncEnabled()) return;
                v.setText("Syncing…");
                Sync.now(new Runnable() {
                    public void run() { v.setText(Sync.label(SettingsActivity.this)); }
                });
            }
        });

        section("Appearance");
        row("Theme", prefs.darkTheme() ? "Dark" : "Light", new Action() {
            public void run(TextView v) {
                prefs.setDarkTheme(!prefs.darkTheme());
                restartHome();
            }
        });
        row("Film & Series Previews", HOME_PREVIEW[prefs.homePreviews()], new Action() {
            public void run(TextView v) {
                prefs.setHomePreviews((prefs.homePreviews() + 1) % HOME_PREVIEW.length);
                v.setText(HOME_PREVIEW[prefs.homePreviews()]);
            }
        });

        section("Hide What You Don't Watch");
        row("Countries & Languages", FilterSettings.countriesLabel(prefs), new Action() {
            public void run(TextView v) { FilterSettings.countries(SettingsActivity.this, prefs, v); }
        });
        row("Rename Categories", "Give categories your own names", new Action() {
            public void run(TextView v) { FilterSettings.rename(SettingsActivity.this, prefs); }
        });
        row("Hidden Categories", FilterSettings.hiddenLabel(prefs), new Action() {
            public void run(TextView v) { FilterSettings.hidden(SettingsActivity.this, prefs, v); }
        });

        section("Customise Home Screen");
        for (int i = 0; i < Prefs.HOME_KEYS.length; i++) {
            final String key = Prefs.HOME_KEYS[i];
            row(Prefs.HOME_NAMES[i], prefs.homeShows(key) ? "On" : "Off", new Action() {
                public void run(TextView v) {
                    prefs.setHomeShows(key, !prefs.homeShows(key));
                    v.setText(prefs.homeShows(key) ? "On" : "Off");
                }
            });
        }

        if (prefs.recBlockedCount() > 0) {
            row("Because You Watched", prefs.recBlockedCount() + " turned off  ·  Bring back", new Action() {
                public void run(TextView v) {
                    prefs.clearRecBlocks();
                    v.setText("All back on");
                }
            });
        }

        section("Subtitles");
        row("Size", SUB_SIZES[prefs.subtitleSize()], new Action() {
            public void run(TextView v) {
                prefs.setSubtitleSize((prefs.subtitleSize() + 1) % SUB_SIZES.length);
                v.setText(SUB_SIZES[prefs.subtitleSize()]);
                updateSample();
            }
        });
        row("Colour", PlayerActivity.SUB_COLOR_NAMES[prefs.subtitleColor()], new Action() {
            public void run(TextView v) {
                prefs.setSubtitleColor((prefs.subtitleColor() + 1) % PlayerActivity.SUB_COLORS.length);
                v.setText(PlayerActivity.SUB_COLOR_NAMES[prefs.subtitleColor()]);
                updateSample();
            }
        });
        row("Background", prefs.subtitleBackground() ? "On" : "Off", new Action() {
            public void run(TextView v) {
                prefs.setSubtitleBackground(!prefs.subtitleBackground());
                v.setText(prefs.subtitleBackground() ? "On" : "Off");
                updateSample();
            }
        });
        row("Background Opacity", PlayerActivity.SUB_OPACITY_NAMES[prefs.subtitleOpacity()], new Action() {
            public void run(TextView v) {
                prefs.setSubtitleOpacity((prefs.subtitleOpacity() + 1) % PlayerActivity.SUB_OPACITY_ALPHA.length);
                v.setText(PlayerActivity.SUB_OPACITY_NAMES[prefs.subtitleOpacity()]);
                if (!prefs.subtitleBackground()) {
                    Toast.makeText(SettingsActivity.this, "Turn Background on to see this", Toast.LENGTH_SHORT).show();
                }
                updateSample();
            }
        });
        addSample();

        section("Playback");
        row("Video Player", prefs.vlcBroken() ? "Android player (VLC crashed — select to retry)" : ENGINES[prefs.engineMode()], new Action() {
            public void run(TextView v) {
                if (prefs.vlcBroken()) {
                    prefs.setVlcBroken(false); // give VLC another go
                    prefs.raw().edit().putInt("vlc_crashes", 0).apply();
                } else {
                    prefs.setEngineMode((prefs.engineMode() + 1) % ENGINES.length);
                }
                v.setText(ENGINES[prefs.engineMode()]);
            }
        });
        final String crash = App.lastCrash(this);
        if (crash != null) {
            row("Last Error Report", "View", new Action() {
                public void run(TextView v) { showCrash(crash); }
            });
        }
        row("Remembered Player Choices", prefs.playerChoiceCount() == 0 ? "None" : prefs.playerChoiceCount() + "  ·  Reset", new Action() {
            public void run(TextView v) {
                prefs.clearPlayerChoices();
                v.setText("None");
                Toast.makeText(SettingsActivity.this, "Everything will use the default player again", Toast.LENGTH_SHORT).show();
            }
        });
        row("Live Stream Format", liveLabel(), new Action() {
            public void run(TextView v) {
                prefs.setLiveFormat("ts".equals(prefs.liveFormat()) ? "m3u8" : "ts");
                v.setText(liveLabel());
            }
        });
        row("Picture in Picture", PlayerActivity.pipEnabled(this) ? "On" : "Off", new Action() {
            public void run(TextView v) {
                boolean on = !PlayerActivity.pipEnabled(SettingsActivity.this);
                prefs.raw().edit().putBoolean("pip", on).apply();
                v.setText(on ? "On" : "Off");
            }
        });
        row("Fix Frozen Video Automatically", prefs.autoRecover() ? "On" : "Off", new Action() {
            public void run(TextView v) {
                prefs.setAutoRecover(!prefs.autoRecover());
                v.setText(prefs.autoRecover() ? "On" : "Off");
            }
        });
        row("User Agent", prefs.userAgent(), new Action() {
            public void run(TextView v) { editUserAgent(v); }
        });

        section("Downloads");
        row("Download over Wi-Fi only", Downloads.wifiOnly(this) ? "On" : "Off", new Action() {
            public void run(TextView v) {
                Downloads.setWifiOnly(SettingsActivity.this, !Downloads.wifiOnly(SettingsActivity.this));
                v.setText(Downloads.wifiOnly(SettingsActivity.this) ? "On" : "Off");
                Toast.makeText(SettingsActivity.this, "Applies to new downloads", Toast.LENGTH_SHORT).show();
            }
        });

        section("Library");
        row("Refresh Automatically", refreshLabel(prefs.refreshHours()), new Action() {
            public void run(TextView v) {
                int i = 0;
                for (int k = 0; k < REFRESH_HOURS.length; k++) if (REFRESH_HOURS[k] == prefs.refreshHours()) i = k;
                prefs.setRefreshHours(REFRESH_HOURS[(i + 1) % REFRESH_HOURS.length]);
                v.setText(refreshLabel(prefs.refreshHours()));
            }
        });
        row("Refresh Now", lastUpdated(), new Action() {
            public void run(final TextView v) { refreshNow(v); }
        });
        row("Clear Watch History", "", new Action() {
            public void run(TextView v) {
                prefs.clearHistory();
                Toast.makeText(SettingsActivity.this, "Watch history cleared", Toast.LENGTH_SHORT).show();
            }
        });

        row("Show Tutorial", "Quick tour of the basics", new Action() {
            public void run(TextView v) {
                Coach.restart(SettingsActivity.this);
                restartHome();
            }
        });

        section("About");
        String ver = "";
        try {
            ver = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception ignored) {
        }
        row("Version", "YM Player " + ver, null);
        row("Pictures", ImageLoader.report(), null); // what went wrong if posters or logos don't show
        row("Check for Updates", "Get the latest version", new Action() {
            public void run(TextView v) { Updater.check(SettingsActivity.this, true); }
        });
        row("What's New", "What changed in this version", new Action() {
            public void run(TextView v) { WhatsNew.show(SettingsActivity.this, WhatsNew.notes(SettingsActivity.this)); }
        });
        TextView credit = Ui.medium(this, "Developed by Yousuf Miah", 13, Ui.TEXT2);
        credit.setGravity(Gravity.CENTER);
        credit.setPadding(0, Ui.dp(this, 22), 0, Ui.dp(this, 10));
        list.addView(credit, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    void showCrash(String text) {
        TextView t = Ui.text(this, text, 12, Ui.TEXT);
        t.setTypeface(android.graphics.Typeface.MONOSPACE);
        int p = Ui.dp(this, 20);
        t.setPadding(p, p, p, p);
        ScrollView sv = new ScrollView(this);
        sv.addView(t);
        new AlertDialog.Builder(this, Ui.DARK ? android.R.style.Theme_Material_Dialog_Alert : android.R.style.Theme_Material_Light_Dialog_Alert)
                .setTitle("Last error report")
                .setView(sv)
                .setPositiveButton("OK", null)
                .setNegativeButton("Delete report", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { App.clearCrash(SettingsActivity.this); }
                })
                .show();
    }

    static final String[] ENGINES = {"Automatic — VLC for Live TV", "Android player for everything", "VLC for everything"};
    static final String[] PREVIEW = {"Off", "On (muted)", "On with sound"};
    static final int[] REFRESH_HOURS = {12, 24, 6, 0, -1};

    static String refreshLabel(int h) {
        if (h < 0) return "Only when I ask";
        if (h == 0) return "Every time the app opens";
        if (h == 24) return "Once a day";
        return "Every " + h + " hours";
    }

    private String lastUpdated() {
        long t = prefs.lastRefresh();
        if (t == 0) return "Not yet";
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat(
                android.text.format.DateUtils.isToday(t) ? "'Updated today at' HH:mm" : "'Updated' d MMM, HH:mm", java.util.Locale.UK);
        return f.format(new java.util.Date(t));
    }

    private void refreshNow(final TextView v) {
        if (Repo.isRefreshing()) return;
        v.setText("Updating…");
        final XtreamApi api = new XtreamApi(prefs);
        Async.run(new Async.Work<Boolean>() {
            public Boolean run() throws Exception {
                Repo.refreshAll(api, prefs);
                return true;
            }
        }, new Async.Done<Boolean>() {
            public void done(Boolean ok, Exception e) {
                if (isFinishing()) return;
                v.setText(e != null ? "Failed — " + Async.message(e) : lastUpdated());
            }
        });
    }

    private void switchTo(String id) {
        prefs.setCurrent(id);
        Repo.clear();
        ImageLoader.setUserAgent(prefs.userAgent());
        restartHome();
    }

    private void restartHome() {
        Intent i = new Intent(this, prefs.hasAccount() ? MainActivity.class : LoginActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK | Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(i);
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
    }

    private void confirmRemove(final Prefs.Account a) {
        new AlertDialog.Builder(this, Ui.DARK ? android.R.style.Theme_Material_Dialog_Alert : android.R.style.Theme_Material_Light_Dialog_Alert)
                .setTitle("Remove " + a.label() + "?")
                .setMessage("Its favourites and watch history will be deleted from this device.")
                .setPositiveButton("Remove", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        Repo.deleteFiles(a.server, a.user);
                        prefs.removeAccount(a.id);
                        Repo.clear();
                        restartHome();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private TextView sample;

    /** A mock video frame showing how subtitles will look. */
    private void addSample() {
        android.widget.FrameLayout frame = new android.widget.FrameLayout(this);
        frame.setBackground(new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR, new int[]{0xFF3B5B8C, 0xFF6C4A7E, 0xFFB0705A}));
        frame.setClipToOutline(true);
        frame.setOutlineProvider(android.view.ViewOutlineProvider.BACKGROUND);
        ((android.graphics.drawable.GradientDrawable) frame.getBackground()).setCornerRadius(Ui.dp(this, 12));
        sample = Ui.text(this, "This is how your subtitles will look.", 17, 0xFFFFFFFF);
        sample.setTypeface(Ui.semibold());
        sample.setPadding(Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4));
        android.widget.FrameLayout.LayoutParams sp = new android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        sp.bottomMargin = Ui.dp(this, 22);
        frame.addView(sample, sp);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 150));
        lp.setMargins(Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 12), Ui.dp(this, 12));
        pane.addView(frame, lp);
        updateSample();
    }

    private void updateSample() {
        if (sample == null) return;
        float[] sizes = {14, 17, 20, 24};
        sample.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Ui.sp(this, sizes[prefs.subtitleSize()]));
        sample.setTextColor(PlayerActivity.SUB_COLORS[prefs.subtitleColor()]);
        if (prefs.subtitleBackground()) {
            sample.setBackgroundColor(PlayerActivity.SUB_OPACITY_ALPHA[prefs.subtitleOpacity()] << 24);
            sample.setShadowLayer(0, 0, 0, 0);
        } else {
            sample.setBackgroundColor(0);
            sample.setShadowLayer(Ui.dp(this, 4), 0, Ui.dp(this, 1), 0xE6000000);
        }
    }

    private String liveLabel() {
        return "ts".equals(prefs.liveFormat()) ? "MPEG-TS" : "HLS";
    }

    /** The rows of the section being built: one pane of glass, a fine line between them. */
    private LinearLayout pane;

    private void section(String name) {
        TextView t = Ui.medium(this, name, 14, Ui.TEXT2);
        t.setTypeface(Ui.semibold());
        t.setPadding(Ui.dp(this, 18), Ui.dp(this, 24), 0, Ui.dp(this, 9));
        list.addView(t);
        pane = new LinearLayout(this);
        pane.setOrientation(LinearLayout.VERTICAL);
        pane.setBackground(Ui.glass(this, 22));
        pane.setClipToOutline(true); // a pressed row keeps to the rounded corners
        list.addView(pane, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    /** A line about what a setting does, for the ones whose name doesn't say it all. */
    private static String about(String label) {
        switch (label) {
            case "Sync With Your Other Devices": return "Favourites, history and where you were, encrypted on this device";
            case "Film & Series Previews": return "Plays behind a film or series you were part way through";
            case "Countries & Languages": return "Choose which ones you want to see";
            case "Video Player": return "What plays your films, series and channels";
            case "Live Stream Format": return "Try the other one if channels won't start";
            case "Fix Frozen Video Automatically": return "Reconnects when the picture stops";
            case "User Agent": return "How the app introduces itself to your provider";
            case "Refresh Automatically": return "How often new films and series are looked for";
            case "Picture in Picture": return "Keeps playing in a small window when you leave";
            case "Download over Wi-Fi only": return "Saves your mobile data";
            default: return null;
        }
    }

    /** A setting's value on the right: words, or a switch for things that are simply on or off. */
    static final class Value extends TextView {
        private boolean sw;
        private float at = -1;
        private android.animation.ValueAnimator slide;
        private final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);

        Value(android.content.Context c) { super(c); }

        void asSwitch() { sw = true; at = on() ? 1 : 0; requestLayout(); }

        private boolean on() { return "On".contentEquals(getText()); }

        @Override
        protected void onTextChanged(CharSequence s, int a, int b, int c) {
            super.onTextChanged(s, a, b, c);
            if (!sw) return;
            if (slide != null) slide.cancel();
            slide = android.animation.ValueAnimator.ofFloat(at, on() ? 1 : 0);
            slide.setDuration(200);
            slide.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
                public void onAnimationUpdate(android.animation.ValueAnimator v) { at = (Float) v.getAnimatedValue(); invalidate(); }
            });
            slide.start();
        }

        @Override
        protected void onMeasure(int w, int h) {
            if (sw) setMeasuredDimension(Ui.dp(getContext(), 52), Ui.dp(getContext(), 30));
            else super.onMeasure(w, h);
        }

        @Override
        protected void onDraw(android.graphics.Canvas c) {
            if (!sw) { super.onDraw(c); return; }
            float w = getWidth(), h = getHeight(), r = h / 2f, k = r - Ui.dp(getContext(), 3);
            paint.setColor(Ambient.mix(Ui.DARK ? 0xFF5A5B70 : 0xFFC2C2CC, 0xFF34C759, at));
            c.drawRoundRect(0, 0, w, h, r, r, paint);
            paint.setColor(0xFFFFFFFF);
            c.drawCircle(r + (w - 2 * r) * at, r, k, paint);
        }
    }

    private TextView row(String label, String value, final Action action) {
        if (pane.getChildCount() > 0) {
            View line = new View(this);
            line.setBackgroundColor(Ui.DARK ? 0x1AFFFFFF : 0x14000000);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Ui.dp(this, 0.5f)));
            lp.leftMargin = Ui.dp(this, 18);
            pane.addView(line, lp);
        }
        final LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        int p = Ui.dp(this, 18);
        r.setPadding(p, Ui.dp(this, 13), p, Ui.dp(this, 13));
        r.setMinimumHeight(Ui.dp(this, 52));
        LinearLayout names = new LinearLayout(this);
        names.setOrientation(LinearLayout.VERTICAL);
        names.addView(Ui.medium(this, label, 15, Ui.TEXT));
        String more = about(label);
        if (more != null) {
            TextView d = Ui.text(this, more, 12, Ui.TEXT2);
            d.setPadding(0, Ui.dp(this, 3), 0, 0);
            names.addView(d);
        }
        final Value v = new Value(this);
        v.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Ui.sp(this, 13.5f));
        v.setTypeface(Ui.medium());
        v.setIncludeFontPadding(false);
        v.setLineSpacing(0, 1.15f);
        v.setTextColor(Ui.TEXT2);
        v.setGravity(Gravity.END);
        Ui.lines(v, 2);
        v.setText(value);
        boolean onOff = action != null && ("On".equals(value) || "Off".equals(value)) && !label.endsWith("Previews") && !label.equals("Sync Now");
        if (onOff) {
            r.addView(names, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            v.asSwitch();
            LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            vlp.leftMargin = Ui.dp(this, 14);
            r.addView(v, vlp);
        } else {
            // The words share the row: the name (and what it does) first, the value in what's left
            boolean empty = value == null || value.isEmpty();
            r.addView(names, new LinearLayout.LayoutParams(more != null || empty ? 0 : ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, more != null ? 1.5f : empty ? 1 : 0));
            LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(empty ? ViewGroup.LayoutParams.WRAP_CONTENT : 0, ViewGroup.LayoutParams.WRAP_CONTENT, empty ? 0 : 1);
            vlp.leftMargin = Ui.dp(this, 14);
            r.addView(v, vlp);
            if (action != null) {
                TextView go = Ui.medium(this, "›", 19, Ui.TEXT3);
                go.setPadding(Ui.dp(this, 9), 0, 0, Ui.dp(this, 2));
                r.addView(go);
            }
        }
        if (action != null) {
            Ui.ripple(r, null, 0);
            r.setFocusable(true);
            r.setOnClickListener(new View.OnClickListener() {
                public void onClick(View view) { action.run(v); }
            });
        }
        pane.addView(r, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return v;
    }

    private void loadStatus() {
        final XtreamApi api = new XtreamApi(prefs);
        Async.run(new Async.Work<JSONObject>() {
            public JSONObject run() throws Exception { return api.login(); }
        }, new Async.Done<JSONObject>() {
            public void done(JSONObject r, Exception e) {
                if (isFinishing()) return;
                statusValue.setText(e != null ? "Offline — " + Async.message(e) : XtreamApi.describeAccount(r).replace("Status: ", ""));
            }
        });
    }

    private void editUserAgent(final TextView value) {
        final EditText e = new EditText(this);
        e.setInputType(InputType.TYPE_CLASS_TEXT);
        e.setText(prefs.userAgent());
        new AlertDialog.Builder(this, Ui.DARK ? android.R.style.Theme_Material_Dialog_Alert : android.R.style.Theme_Material_Light_Dialog_Alert)
                .setTitle("User Agent")
                .setMessage("Some providers only allow certain apps. Try IPTVSmartersPlayer or VLC/3.0.20 if streams fail.")
                .setView(e)
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        prefs.setUserAgent(e.getText().toString().trim());
                        ImageLoader.setUserAgent(prefs.userAgent());
                        value.setText(prefs.userAgent());
                    }
                })
                .setNeutralButton("Default", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        prefs.setUserAgent(Prefs.DEFAULT_UA);
                        ImageLoader.setUserAgent(Prefs.DEFAULT_UA);
                        value.setText(prefs.userAgent());
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

}
