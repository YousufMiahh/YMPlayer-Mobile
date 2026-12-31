package com.ymplayer.mobile;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/** Series page: backdrop and details, season pills, and a shelf of episodes. */
public class SeriesActivity extends Activity {
    private Prefs prefs;
    private XtreamApi api;
    private Item series;

    private ImageView backdrop;
    private TextView title, meta, plot, epLabel;
    private LinearLayout buttons, seasonRow, episodeRow;
    private Button playBtn;
    private android.widget.ScrollView scroll;
    private String trailer;
    private final TreeMap<Integer, List<Item>> seasons = new TreeMap<>();
    private int activeSeason = Integer.MIN_VALUE;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        prefs = new Prefs(this);
        api = new XtreamApi(prefs);
        try {
            series = Item.fromJson(new JSONObject(getIntent().getStringExtra("series")));
        } catch (Exception e) {
            finish();
            return;
        }

        Ui.edgeToEdge(this);
        FrameLayout root = new FrameLayout(this);
        Ambient.install(this, Ambient.SERIES, true);
        scroll = new android.widget.ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(0, 0, 0, Ui.dp(this, 32));
        scroll.addView(page);
        root.addView(scroll, match());

        FrameLayout top = new BrowsePage.AspectFrame(this, 9f / 16f);
        backdrop = new ImageView(this);
        backdrop.setScaleType(ImageView.ScaleType.CENTER_CROP);
        backdrop.setAlpha(0f);
        top.addView(backdrop, match());
        FrameLayout previewHost = new FrameLayout(this); // the muted preview, under the artwork until it starts
        top.addView(previewHost, 0, match());
        preview = new Preview(this, prefs, api, previewHost, backdrop);
        preview.setPicture(Engine.PIC_FILL);
        View fade = new View(this);
        fade.setBackground(Ui.pageScrimBottom());
        top.addView(fade, match());
        View topShade = new View(this);
        topShade.setBackground(new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x99000000, 0x00000000}));
        top.addView(topShade, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.statusBar(this) + Ui.dp(this, 60), Gravity.TOP));
        page.addView(top, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        int side = Ui.dp(this, 16);
        info.setPadding(side, Ui.dp(this, 4), side, 0);
        title = Ui.lines(Ui.title(this, series.name, 24), 3);
        meta = Ui.lines(Ui.medium(this, series.info == null ? "" : series.info, 13, Ui.TEXT2), 2);
        meta.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 14));
        epLabel = Ui.oneLine(Ui.medium(this, "", 13, Ui.TEXT2));
        epLabel.setPadding(0, Ui.dp(this, 12), 0, 0);
        epLabel.setVisibility(View.GONE);
        plot = Ui.lines(Ui.text(this, series.plot == null ? "" : series.plot, 14, Ui.TEXT), 6);
        plot.setLineSpacing(0, 1.3f);
        plot.setPadding(0, Ui.dp(this, 14), 0, 0);
        buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.VERTICAL);
        info.addView(title);
        info.addView(meta);
        info.addView(buttons);
        info.addView(epLabel);
        info.addView(plot);
        page.addView(info);

        // Season picker + episode list
        LinearLayout seasonBar = new LinearLayout(this);
        seasonBar.setGravity(Gravity.CENTER_VERTICAL);
        seasonBar.setPadding(side, Ui.dp(this, 22), side, Ui.dp(this, 6));
        seasonRow = seasonBar;
        page.addView(seasonBar);
        // Season download progress: "Season 2: 3 of 10 downloaded · about 38 min left"
        dlLine = Ui.text(this, "", 12.5f, Ui.TEXT2);
        dlLine.setPadding(side, 0, side, Ui.dp(this, 6));
        dlLine.setVisibility(View.GONE);
        page.addView(dlLine);
        episodeRow = new LinearLayout(this);
        episodeRow.setOrientation(LinearLayout.VERTICAL);
        page.addView(episodeRow);

        View back = DetailUi.backButton(this);
        root.addView(back, DetailUi.backParams(this));
        new LogoHeader(this, root, scroll, title, back, Tmdb.TV, series.name, series.tmdb);
        setContentView(root);
        loadBackdrop(series.icon);
        buildButtons();
        load();
    }

    private FrameLayout.LayoutParams match() {
        return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }

    private void loadBackdrop(String url) {
        if (url == null) return;
        ImageLoader.load(backdrop, url, 1280, 720);
        Ambient.tint(this, url);
        backdrop.animate().alpha(1f).setDuration(500).start();
    }

    // ------------------------------------------------------------ buttons

    private Item lastWatched() {
        for (Item h : prefs.history(false)) {
            if (Item.EPISODE.equals(h.type) && series.id.equals(h.parentId)) return h;
        }
        return null;
    }

    private Item heroTarget;

    private Item firstEpisode() {
        for (Map.Entry<Integer, List<Item>> e : seasons.entrySet()) {
            if (e.getKey() > 0 && !e.getValue().isEmpty()) return e.getValue().get(0);
        }
        return seasons.isEmpty() || seasons.firstEntry().getValue().isEmpty() ? null : seasons.firstEntry().getValue().get(0);
    }

    /** The episode after this one (into the next season), or null. */
    private Item after(Item ep) {
        boolean next = false;
        for (Map.Entry<Integer, List<Item>> e : seasons.entrySet()) {
            if (e.getKey() == 0) continue;
            for (Item x : e.getValue()) {
                if (next) return x;
                if (x == ep) next = true;
            }
        }
        return null;
    }

    private void buildButtons() {
        buttons.removeAllViews();
        final Item last = lastWatched();
        Item match = last != null ? find(last.id) : null;
        Item first = firstEpisode();
        // Netflix: carry on with the one you were on (or the next one, once it's finished)
        Item target = match != null ? match : first;
        if (match != null && prefs.isWatched(match)) {
            Item nx = after(match);
            if (nx != null) target = nx;
        }
        heroTarget = target;
        long pos = target != null ? prefs.position(target) : 0, dur = target != null ? prefs.duration(target) : 0;
        boolean resume = target != null && (pos > 0 || prefs.isUpNext(target) || (match != null && target != first));
        String name = target == null ? "" : shortName(target).replace(" · E", resume ? ": Ep. " : ": E");
        final Item go = target;
        playBtn = Ui.primary(this, ((resume ? "▶  Resume " : "▶  Play ") + name).trim());
        playBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { if (go != null) { preview.stop(); playEpisode(go); } }
        });
        buttons.addView(playBtn, DetailUi.fullWidth(this, 0));
        buttons.addView(resume
                ? DetailUi.secondary(this, "↻  Play From Beginning", new View.OnClickListener() {
                    public void onClick(View v) {
                        if (go == null) return;
                        preview.stop();
                        prefs.setPosition(go, 0);
                        playEpisode(go);
                    }
                })
                : DetailUi.secondary(this, "Audio & Subtitles", new View.OnClickListener() {
                    public void onClick(View v) { DetailUi.audioSubtitles(SeriesActivity.this, prefs); }
                }), DetailUi.fullWidth(this, 10));
        for (Map.Entry<Integer, List<Item>> x : seasons.entrySet()) if (x.getValue().contains(target)) { fillSeason(x.getKey()); break; }
        if (target != null) {
            epLabel.setText(Episodes.unnamed(target) ? name : name + "  ·  " + target.name);
            epLabel.setVisibility(View.VISIBLE);
            if (target.plot != null) plot.setText(target.plot);
        }
        LinearLayout actions = new LinearLayout(this);
        actions.setPadding(0, Ui.dp(this, 14), 0, 0);
        actions.addView(DetailUi.action(this, Icon.Kind.LIST, "Episodes", Ui.TEXT, new View.OnClickListener() {
            public void onClick(View v) { showEpisodes(); }
        }));
        final boolean fav = prefs.isFav(series);
        actions.addView(DetailUi.action(this, fav ? Icon.Kind.HEART_FILLED : Icon.Kind.HEART, "Favourite", fav ? Ui.RED : Ui.TEXT, new View.OnClickListener() {
            public void onClick(View v) {
                prefs.toggleFav(series);
                buildButtons();
            }
        }));
        if (trailer != null) {
            actions.addView(DetailUi.action(this, Icon.Kind.TRAILER, "Trailer", Ui.TEXT, new View.OnClickListener() {
                public void onClick(View v) { preview.stop(); TrailerActivity.open(SeriesActivity.this, trailer); }
            }));
        }
        buttons.addView(actions);
        schedulePreview();
    }

    /** Episodes & More: down to the season, on the episode you'd play. */
    private void showEpisodes() {
        if (seasons.isEmpty()) return;
        Integer want = null;
        if (heroTarget != null) for (Map.Entry<Integer, List<Item>> e : seasons.entrySet()) if (e.getValue().contains(heroTarget)) want = e.getKey();
        if (want != null && want != activeSeason) showSeason(want);
        scroll.post(new Runnable() {
            public void run() {
                int y = seasonRow.getTop();
                List<Item> l = seasons.get(activeSeason);
                int at = l == null || heroTarget == null ? -1 : l.indexOf(heroTarget);
                if (at > 0 && at < episodeRow.getChildCount()) y = episodeRow.getTop() + episodeRow.getChildAt(at).getTop() - Ui.dp(SeriesActivity.this, 60);
                scroll.smoothScrollTo(0, Math.max(0, y));
            }
        });
    }

    // ------------------------------------------------------------ preview

    private Preview preview;
    private boolean resumedNow;

    private final Runnable startPreview = new Runnable() {
        public void run() {
            long pos = heroTarget == null ? 0 : prefs.position(heroTarget);
            if (!resumedNow || pos <= 0 || prefs.homePreviews() == 0) return;
            preview.play(heroTarget, pos);
        }
    };

    /** Something you were part way through plays (muted) in the picture at the top, from where you were. */
    private void schedulePreview() {
        Async.MAIN.removeCallbacks(startPreview);
        if (heroTarget != null && prefs.position(heroTarget) > 0 && !preview.isPlaying(heroTarget)) Async.MAIN.postDelayed(startPreview, 2000);
    }

    private String shortName(Item ep) {
        for (Map.Entry<Integer, List<Item>> s : seasons.entrySet()) {
            if (s.getValue().contains(ep)) return "S" + s.getKey() + " · E" + ep.num;
        }
        return "E" + ep.num;
    }

    private Item find(String episodeId) {
        for (List<Item> l : seasons.values()) for (Item e : l) if (e.id.equals(episodeId)) return e;
        return null;
    }

    private void playEpisode(Item ep) {
        for (List<Item> l : seasons.values()) {
            int i = l.indexOf(ep);
            if (i >= 0) {
                Open.play(this, l, i);
                return;
            }
        }
    }

    // ------------------------------------------------------------ data

    private void load() {
        meta.setText("Loading episodes…");
        Async.run(new Async.Work<JSONObject>() {
            public JSONObject run() throws Exception { return api.seriesInfo(series.id); }
        }, new Async.Done<JSONObject>() {
            public void done(JSONObject r, Exception e) {
                if (isFinishing()) return;
                if (e != null || r == null) {
                    meta.setText("Couldn't load episodes — " + Async.message(e));
                    return;
                }
                parse(r);
            }
        });
    }

    private void parse(JSONObject r) {
        JSONObject info = r.optJSONObject("info");
        if (info != null) {
            seriesTmdb = MovieActivity.str(info, "tmdb", MovieActivity.str(info, "tmdb_id", null));
            String p = MovieActivity.str(info, "plot", null);
            if (p != null) {
                series.plot = p;
                plot.setText(p);
            }
            String year = MovieActivity.str(info, "releaseDate", MovieActivity.str(info, "releasedate", null));
            if (year != null && year.length() >= 4) year = year.substring(0, 4);
            String m = XtreamApi.joinNonEmpty(year, MovieActivity.str(info, "genre", null),
                    XtreamApi.rating(MovieActivity.str(info, "rating", null)));
            meta.setText(m == null ? "" : m);
            JSONArray bd = info.optJSONArray("backdrop_path");
            String bdu = bd != null && bd.length() > 0 ? bd.optString(0, null) : null;
            if (bdu != null && !bdu.isEmpty()) loadBackdrop(bdu);
            else if (series.icon == null) loadBackdrop(MovieActivity.str(info, "cover", null));
            if (series.icon == null) series.icon = MovieActivity.str(info, "cover", null);
            trailer = TrailerActivity.youtubeId(MovieActivity.str(info, "youtube_trailer", MovieActivity.str(info, "trailer", null)));
        } else {
            meta.setText(series.info == null ? "" : series.info);
        }

        Object eps = r.opt("episodes");
        if (eps instanceof JSONObject) {
            JSONObject o = (JSONObject) eps;
            Iterator<String> keys = o.keys();
            while (keys.hasNext()) {
                String k = keys.next();
                addEpisodes(o.optJSONArray(k), parseInt(k, 0));
            }
        } else if (eps instanceof JSONArray) {
            JSONArray a = (JSONArray) eps;
            for (int i = 0; i < a.length(); i++) {
                Object x = a.opt(i);
                if (x instanceof JSONArray) addEpisodes((JSONArray) x, i + 1);
                else if (x instanceof JSONObject) {
                    JSONArray one = new JSONArray();
                    one.put(x);
                    addEpisodes(one, 0);
                }
            }
        }

        seasonRow.removeAllViews();
        if (seasons.isEmpty()) {
            meta.setText("No episodes found for this series");
            return;
        }
        Item last = lastWatched();
        Item lastEp = last == null ? null : find(last.id);
        int startSeason = seasons.firstKey();
        if (lastEp != null) {
            for (Map.Entry<Integer, List<Item>> s : seasons.entrySet()) if (s.getValue().contains(lastEp)) startSeason = s.getKey();
        }
        showSeason(startSeason);
        buildButtons();
    }

    private static String seasonName(int k) { return k == 0 ? "Specials" : "Season " + k; }

    private TextView seasonPicker, dlLine;
    private String seriesTmdb;

    private boolean paused;

    private final Runnable dlTick = new Runnable() {
        public void run() {
            if (paused || isFinishing()) return; // not on screen: don't keep checking
            if (updateDownloadLine()) Async.MAIN.postDelayed(this, 1500);
        }
    };

    /** Overall progress of this season's downloads. @return true while some are still going */
    private boolean updateDownloadLine() {
        List<Item> eps = seasons.get(activeSeason);
        if (eps == null || dlLine == null) return false;
        List<Downloads.Entry> mine = new ArrayList<>();
        for (Item ep : eps) {
            Downloads.Entry e = Downloads.find(this, ep);
            if (e != null) mine.add(e);
        }
        if (mine.isEmpty()) {
            dlLine.setVisibility(View.GONE);
            return false;
        }
        java.util.Map<Long, Downloads.Status> st = Downloads.statuses(this, mine);
        int done = 0, waiting = 0, running = 0;
        long remaining = 0, speed = 0, doneBytes = 0;
        for (Downloads.Entry e : mine) {
            Downloads.Status s = e.id < 0 ? null : st.get(e.id);
            if (s == null) { waiting++; continue; }
            if (s.state == Downloads.DONE) { done++; doneBytes += s.total; continue; }
            if (s.state == Downloads.FAILED) continue;
            running++;
            if (s.total > 0) remaining += s.total - s.done;
            speed += s.speed;
        }
        boolean active = running + waiting > 0;
        if (!active && done == 0) {
            dlLine.setVisibility(View.GONE);
            return false;
        }
        if (waiting > 0 && done > 0) remaining += waiting * (doneBytes / done); // guess the rest from the ones done
        String left = speed > 0 && remaining > 0 && (waiting == 0 || done > 0) ? Downloads.timeLeft(remaining * 1000 / speed) : null;
        dlLine.setText(seasonName(activeSeason) + ":  " + done + " of " + mine.size() + " downloaded"
                + (active ? (left != null ? "  ·  about " + left : "  ·  downloading…") : ""));
        dlLine.setVisibility(View.VISIBLE);
        if (active && waiting > 0) Downloads.pump(this, api);
        return active;
    }

    private void downloadSeason(List<Item> eps, String what) {
        int n = Downloads.startAll(this, api, eps);
        android.widget.Toast.makeText(this, n == 0 ? what + " is already downloading or downloaded"
                : "Downloading " + n + (n == 1 ? " episode" : " episodes") + " one at a time", android.widget.Toast.LENGTH_SHORT).show();
        buildEpisodes();
        Async.MAIN.removeCallbacks(dlTick);
        Async.MAIN.post(dlTick);
    }

    private void buildSeasonBar() {
        seasonRow.removeAllViews();
        if (seasons.size() == 1) {
            TextView t = Ui.title(this, seasonName(activeSeason), 17);
            seasonRow.addView(t);
        } else {
            seasonPicker = Page.dropdown(this, seasonName(activeSeason));
            seasonPicker.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    List<Sheet.Option> o = new ArrayList<>();
                    int i = 0, at = 0;
                    for (final Integer k : seasons.keySet()) {
                        if (k == activeSeason) at = i;
                        i++;
                        o.add(new Sheet.Option(seasonName(k) + "  ·  " + seasons.get(k).size() + " episodes", k == activeSeason, new Runnable() {
                            public void run() { showSeason(k); }
                        }));
                    }
                    Sheet.show(SeriesActivity.this, "Seasons", null, o, at);
                }
            });
            seasonRow.addView(seasonPicker);
        }
        final List<Item> eps = seasons.get(activeSeason);
        int seen = eps == null ? 0 : prefs.watchedCount(eps);
        String count = eps == null ? "" : eps.size() + (eps.size() == 1 ? " episode" : " episodes")
                + (seen == 0 ? "" : seen == eps.size() ? "  ·  ✓ watched" : "  ·  " + seen + " watched");
        TextView n = Ui.text(this, count, 13, Ui.TEXT3);
        n.setGravity(Gravity.END);
        seasonRow.addView(n, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        if (eps != null && !eps.isEmpty()) {
            Icon dl = new Icon(this, Icon.Kind.DOWNLOAD, Ui.TEXT);
            int dp = Ui.dp(this, 9);
            dl.setPadding(dp, dp, dp, dp);
            Ui.ripple(dl, null, 20);
            dl.setContentDescription("Download season");
            dl.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    List<Sheet.Option> o = new ArrayList<>();
                    o.add(new Sheet.Option("Download " + seasonName(activeSeason) + "  ·  " + eps.size() + " episodes", false, new Runnable() {
                        public void run() { downloadSeason(eps, seasonName(activeSeason)); }
                    }));
                    if (seasons.size() > 1) {
                        final List<Item> all = new ArrayList<>();
                        for (List<Item> l : seasons.values()) all.addAll(l);
                        o.add(new Sheet.Option("Download All Seasons  ·  " + all.size() + " episodes", false, new Runnable() {
                            public void run() { downloadSeason(all, "The whole series"); }
                        }));
                    }
                    Sheet.show(SeriesActivity.this, "Download", "Episodes download one at a time, in order", o, 0);
                }
            });
            seasonRow.addView(dl, new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)));
        }
    }

    private void addEpisodes(JSONArray arr, int fallbackSeason) {
        if (arr == null) return;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject e = arr.optJSONObject(i);
            if (e == null) continue;
            int season = e.has("season") ? e.optInt("season", fallbackSeason) : fallbackSeason;
            Item it = new Item(Item.EPISODE, e.optString("id"), "");
            String num = MovieActivity.str(e, "episode_num", String.valueOf(i + 1));
            it.num = num;
            it.name = Episodes.title(MovieActivity.str(e, "title", null), num, series.name);
            it.ext = MovieActivity.str(e, "container_extension", "mp4");
            it.parentId = series.id;
            it.parentName = series.name;
            it.parentIcon = series.icon;
            it.season = season;
            it.tmdb = seriesTmdb;
            JSONObject ei = e.optJSONObject("info");
            if (ei != null) {
                String d = MovieActivity.str(ei, "duration", null);
                if (d != null && d.length() == 8) d = MovieActivity.shortDuration(d);
                it.duration = d;
                it.plot = MovieActivity.str(ei, "plot", null);
                it.icon = MovieActivity.str(ei, "movie_image", null);
            }
            if (it.id.isEmpty()) continue;
            List<Item> list = seasons.get(season);
            if (list == null) {
                list = new ArrayList<>();
                seasons.put(season, list);
            }
            list.add(it);
        }
    }

    private void showSeason(int key) {
        boolean changed = key != activeSeason;
        activeSeason = key;
        buildSeasonBar();
        buildEpisodes();
        fillSeason(key);
        Async.MAIN.removeCallbacks(dlTick);
        Async.MAIN.post(dlTick);
        if (changed) {
            episodeRow.setAlpha(0f);
            episodeRow.setTranslationY(Ui.dp(this, 16));
            episodeRow.animate().alpha(1f).translationY(0).setDuration(260)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator(2f)).start();
        }
    }

    private final java.util.Set<Integer> asked = new java.util.HashSet<>();

    /** Many providers send no episode summaries (or names, or pictures): those come from TMDB. */
    private void fillSeason(final int key) {
        final List<Item> eps = seasons.get(key);
        if (eps == null || !asked.add(key)) return;
        final String name = series.name, known = seriesTmdb != null ? seriesTmdb : series.tmdb;
        Async.run(new Async.Work<java.util.Map<Integer, Tmdb.Ep>>() {
            public java.util.Map<Integer, Tmdb.Ep> run() throws Exception {
                return Tmdb.season(getApplicationContext(), Tmdb.findId(getApplicationContext(), Tmdb.TV, name, known), key);
            }
        }, new Async.Done<java.util.Map<Integer, Tmdb.Ep>>() {
            public void done(java.util.Map<Integer, Tmdb.Ep> r, Exception e) {
                if (isFinishing()) return;
                if (r == null) { asked.remove(key); return; } // couldn't be reached: next time you come to it
                if (!Episodes.fill(eps, r)) return;
                if (key == activeSeason) buildEpisodes();
                if (heroTarget != null && eps.contains(heroTarget)) buildButtons();
            }
        });
    }

    /** Netflix-style episode list: thumbnail, title and time on one line, the plot underneath. */
    private void buildEpisodes() {
        episodeRow.removeAllViews();
        final List<Item> eps = seasons.get(activeSeason);
        if (eps == null) return;
        int side = Ui.dp(this, 16);
        for (final Item ep : eps) {
            long pos = prefs.position(ep), dur = prefs.duration(ep);
            boolean watched = prefs.isWatched(ep);
            String sub = watched ? XtreamApi.joinNonEmpty("✓ Watched", ep.duration)
                    : pos > 0 && dur > 0 ? fmt(Math.max(0, dur - pos)) + " left" : ep.duration;
            String img = ep.icon != null ? ep.icon : series.icon;

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(side, Ui.dp(this, 10), side, Ui.dp(this, 10));
            Ui.ripple(row, null, 0);
            LinearLayout line = new LinearLayout(this);
            line.setGravity(Gravity.CENTER_VERTICAL);
            FrameLayout thumb = new FrameLayout(this);
            thumb.setBackground(Ui.glass(this, 10));
            thumb.setClipToOutline(true);
            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            thumb.addView(iv, match());
            Icon play = new Icon(this, Icon.Kind.PLAY, Ui.W1);
            int pp = Ui.dp(this, 9);
            play.setPadding(pp + Ui.dp(this, 2), pp, pp, pp);
            play.setBackground(Ui.rounded(this, 0x80000000, 0, 18));
            thumb.addView(play, new FrameLayout.LayoutParams(Ui.dp(this, 34), Ui.dp(this, 34), Gravity.CENTER));
            if (pos > 0 && dur > 0) {
                FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 3), Gravity.BOTTOM);
                thumb.addView(Cards.progressBar(this, pos / (float) dur), bp);
            }
            ImageLoader.load(iv, img, 400, 225);
            line.addView(thumb, new LinearLayout.LayoutParams(Ui.dp(this, 128), Ui.dp(this, 72)));
            LinearLayout texts = new LinearLayout(this);
            texts.setOrientation(LinearLayout.VERTICAL);
            texts.setPadding(Ui.dp(this, 12), 0, 0, 0);
            TextView t = Ui.lines(Ui.medium(this, Episodes.listed(ep), 14, Ui.TEXT), 2);
            texts.addView(t);
            if (NewEpisodes.is(prefs, ep)) {
                LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                bl.topMargin = Ui.dp(this, 5);
                texts.addView(Cards.newBadge(this, 10), bl);
            }
            if (sub != null && !sub.isEmpty()) {
                TextView d = Ui.text(this, sub, 12, Ui.TEXT2);
                d.setPadding(0, Ui.dp(this, 4), 0, 0);
                texts.addView(d);
            }
            line.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            line.addView(new DownloadButton(this, api, ep, false), new LinearLayout.LayoutParams(Ui.dp(this, 46), ViewGroup.LayoutParams.WRAP_CONTENT));
            row.addView(line);
            if (ep.plot != null && !ep.plot.isEmpty()) {
                TextView pl = Ui.lines(Ui.text(this, ep.plot, 12.5f, Ui.TEXT2), 3);
                pl.setLineSpacing(0, 1.25f);
                pl.setPadding(0, Ui.dp(this, 8), 0, 0);
                row.addView(pl);
            }
            row.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { Open.play(SeriesActivity.this, eps, eps.indexOf(ep)); }
            });
            row.setOnLongClickListener(new View.OnLongClickListener() {
                public boolean onLongClick(View v) {
                    v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                    ItemMenu.show(SeriesActivity.this, prefs, ep, eps, new Runnable() {
                        public void run() {
                            buildSeasonBar();
                            buildEpisodes();
                            buildButtons();
                        }
                    });
                    return true;
                }
            });
            episodeRow.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
    }

    static String fmt(long ms) {
        long s = ms / 1000;
        return s >= 3600 ? String.format(Locale.UK, "%d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60)
                : String.format(Locale.UK, "%d:%02d", s / 60, s % 60);
    }

    private static int parseInt(String s, int def) {
        try {
            return Integer.parseInt(s.trim());
        } catch (Exception e) {
            return def;
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        paused = false;
        resumedNow = true;
        if (!seasons.isEmpty()) {
            buildSeasonBar();
            buildEpisodes();
            buildButtons();
            Async.MAIN.removeCallbacks(dlTick);
            Async.MAIN.post(dlTick);
        }
    }

    @Override
    protected void onPause() {
        paused = true;
        resumedNow = false;
        Async.MAIN.removeCallbacks(startPreview);
        if (preview != null) preview.stop();
        Async.MAIN.removeCallbacks(dlTick);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        Async.MAIN.removeCallbacks(startPreview);
        if (preview != null) preview.release();
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (Sheet.dismiss(this)) return; // close the open menu first
        super.onBackPressed();
    }
}
