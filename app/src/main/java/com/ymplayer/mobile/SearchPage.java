package com.ymplayer.mobile;

import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Search channels, movies and series at once. Ignores punctuation, spaces and accents
 * ("spiderman" finds "Spider-Man"), and each section shows as soon as it's ready.
 */
class SearchPage extends Page {
    private static final String[] TYPES = {Item.LIVE, Item.MOVIE, Item.SERIES};
    private static final String[] TITLES = {"Channels", "Movies", "Series"};
    private static final int MAX = 40;

    private EditText box;
    private Icon clear;
    private ScrollView scroll;
    private final LinearLayout[] slots = new LinearLayout[3];
    private TextView status;
    private final boolean[] ready = new boolean[3];
    private final int[] found = new int[3];
    private volatile int token;
    private boolean shownOnce;
    private final Runnable pending = new Runnable() { public void run() { search(); } };

    SearchPage(MainActivity a) { super(a); }

    int ambient() { return Ambient.SEARCH; }

    View build() {
        LinearLayout page = new LinearLayout(a);
        page.setOrientation(LinearLayout.VERTICAL);
        page.addView(header("Search", null));

        FrameLayout field = new FrameLayout(a);
        field.setPadding(Ui.dp(a, 16), Ui.dp(a, 2), Ui.dp(a, 16), Ui.dp(a, 8));
        box = Ui.input(a, "Channels, movies and series", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        box.setPadding(Ui.dp(a, 44), Ui.dp(a, 12), Ui.dp(a, 44), Ui.dp(a, 12));
        box.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        field.addView(box, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        Icon glass = new Icon(a, Icon.Kind.SEARCH, Ui.TEXT2);
        FrameLayout.LayoutParams gl = new FrameLayout.LayoutParams(Ui.dp(a, 20), Ui.dp(a, 20), Gravity.START | Gravity.CENTER_VERTICAL);
        gl.leftMargin = Ui.dp(a, 14);
        field.addView(glass, gl);
        clear = new Icon(a, Icon.Kind.CLOSE, Ui.TEXT2);
        int cp = Ui.dp(a, 12);
        clear.setPadding(cp, cp, cp, cp);
        Ui.ripple(clear, null, 20);
        clear.setVisibility(View.GONE);
        clear.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                box.setText("");
                box.requestFocus();
                showKeyboard();
            }
        });
        field.addView(clear, new FrameLayout.LayoutParams(Ui.dp(a, 44), Ui.dp(a, 44), Gravity.END | Gravity.CENTER_VERTICAL));
        page.addView(field);

        // All | Live TV | Movies | Series
        LinearLayout chipRow = new LinearLayout(a);
        chipRow.setPadding(Ui.dp(a, 16), 0, Ui.dp(a, 16), Ui.dp(a, 6));
        for (int i = 0; i < 4; i++) {
            final int f = i;
            chips[i] = Ui.oneLine(Ui.medium(a, CHIP_NAMES[i], 13.5f, Ui.TEXT));
            int px = Ui.dp(a, 14), py = Ui.dp(a, 7);
            chips[i].setPadding(px, py, px, py);
            chips[i].setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { setFilter(f); }
            });
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cl.rightMargin = Ui.dp(a, 8);
            chipRow.addView(chips[i], cl);
        }
        page.addView(chipRow);
        paintChips();

        scroll = new ScrollView(a);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipChildren(false);
        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setClipChildren(false);
        col.setPadding(0, 0, 0, Ui.dp(a, NAV_ROOM));
        status = Ui.text(a, "", 14, Ui.TEXT2);
        status.setGravity(Gravity.CENTER);
        status.setPadding(Ui.dp(a, 24), Ui.dp(a, 24), Ui.dp(a, 24), 0);
        col.addView(status, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        for (int i = 0; i < 3; i++) {
            slots[i] = new LinearLayout(a);
            slots[i].setOrientation(LinearLayout.VERTICAL);
            slots[i].setClipChildren(false);
            col.addView(slots[i]);
        }
        scroll.addView(col);
        // Scrolling the results tucks the keyboard away, like most phone apps
        scroll.setOnTouchListener(new View.OnTouchListener() {
            public boolean onTouch(View v, android.view.MotionEvent e) {
                if (e.getActionMasked() == android.view.MotionEvent.ACTION_MOVE) hideKeyboard();
                return false;
            }
        });
        page.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        box.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int x, int y, int z) {}
            public void onTextChanged(CharSequence s, int x, int y, int z) {}
            public void afterTextChanged(Editable s) {
                clear.setVisibility(s.length() > 0 ? View.VISIBLE : View.GONE);
                Async.MAIN.removeCallbacks(pending);
                Async.MAIN.postDelayed(pending, 120);
            }
        });
        box.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int action, KeyEvent e) {
                if (e != null && e.getAction() != KeyEvent.ACTION_DOWN) return true;
                Async.MAIN.removeCallbacks(pending);
                search();
                hideKeyboard();
                return true;
            }
        });
        loadLibrary();
        return page;
    }

    @Override
    void onShown() {
        if (!shownOnce && box.getText().length() == 0) {
            shownOnce = true;
            box.requestFocus();
            box.postDelayed(new Runnable() { public void run() { showKeyboard(); } }, 250);
        }
    }

    @Override
    void onReselect() {
        box.requestFocus();
        box.selectAll();
        showKeyboard();
    }

    @Override
    void onDestroy() { Async.MAIN.removeCallbacks(pending); }

    private void showKeyboard() {
        InputMethodManager imm = (InputMethodManager) a.getSystemService(android.content.Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.showSoftInput(box, InputMethodManager.SHOW_IMPLICIT);
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) a.getSystemService(android.content.Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(box.getWindowToken(), 0);
        box.clearFocus();
    }

    // ------------------------------------------------------------ searching (same as the TV app)

    /**
     * Search has its own background workers (one for loading lists, one for matching) so it can
     * never hold up Live TV, Movies or Series loading elsewhere in the app.
     */
    private static final java.util.concurrent.ExecutorService LOADER = workers("search-load", 1);
    private static final java.util.concurrent.ExecutorService MATCHER = workers("search-match", 2);
    private static final java.util.concurrent.ExecutorService WARMER = workers("search-warm", 1); // never in front of a search

    private static java.util.concurrent.ExecutorService workers(final String name, int n) {
        return java.util.concurrent.Executors.newFixedThreadPool(n, new java.util.concurrent.ThreadFactory() {
            public Thread newThread(final Runnable r) {
                Thread t = new Thread(new Runnable() {
                    public void run() {
                        // Just behind the screen. Not "background": that shares a sliver of the
                        // processor on a slower phone, and someone is waiting for this.
                        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_DEFAULT + 2 * android.os.Process.THREAD_PRIORITY_LESS_FAVORABLE);
                        r.run();
                    }
                }, name);
                t.setDaemon(true);
                return t;
            }
        });
    }

    private void loadLibrary() {
        boolean all = true;
        for (int i = 0; i < 3; i++) {
            ready[i] = Repo.cached(TYPES[i], null) != null;
            all &= ready[i];
        }
        status.setText(all ? "Type to search everything" : "Getting your library ready…");
        for (int i = 0; i < 3; i++) {
            if (ready[i]) { warm(Repo.cached(TYPES[i], null)); continue; }
            final int slot = i;
            Async.runOn(LOADER, new Async.Work<List<Item>>() {
                public List<Item> run() throws Exception {
                    List<Item> l = Repo.streams(api, TYPES[slot], null);
                    warm(l);
                    return l;
                }
            }, new Async.Done<List<Item>>() {
                public void done(List<Item> r, Exception e) {
                    if (a.isFinishing()) return;
                    ready[slot] = true;
                    searchSlot(slot, query(), token);
                    updateStatus();
                }
            });
        }
    }

    /** Gets every name ready to be searched while you're still finding the first letters. */
    private static void warm(final List<Item> all) {
        if (all == null) return;
        WARMER.execute(new Runnable() {
            public void run() { for (Item it : all) it.compact(); }
        });
    }

    /** What each section's last finished search matched, so the next letter only looks through that. */
    private static final class Last {
        final List<Item> all, matched;
        final String q;
        Last(List<Item> all, String q, List<Item> matched) { this.all = all; this.q = q; this.matched = matched; }
    }
    private final Last[] last = new Last[3];

    private String query() { return box.getText().toString().trim().toLowerCase(Locale.UK); }

    /** 0 = All, 1 = Live TV, 2 = Movies, 3 = Series. */
    private int filter;
    private final TextView[] chips = new TextView[4];
    private static final String[] CHIP_NAMES = {"All", "Live TV", "Movies", "Series"};
    private static final int GRID_MAX = 120;

    private void paintChips() {
        for (int i = 0; i < 4; i++) {
            boolean on = i == filter;
            Ui.ripple(chips[i], on ? Ui.tile(a, 18) : Ui.glass(a, 18), 18);
            chips[i].setTextColor(on ? Ui.TEXT : Ui.TEXT2);
            chips[i].setTypeface(on ? Ui.semibold() : Ui.medium());
        }
    }

    /** Show only one type; it then fills the screen as a grid. */
    private void setFilter(int f) {
        if (f == filter) return;
        filter = f;
        paintChips();
        search();
    }

    private boolean shows(int slot) { return filter == 0 || filter == slot + 1; }

    /** Which sections have finished for the current search, and which found something. */
    private int doneMask, hitMask;

    private void search() {
        token++;
        doneMask = 0;
        hitMask = 0;
        for (int i = 0; i < 3; i++) {
            found[i] = 0;
            if (query().length() < 2 || !shows(i)) clear(i);
            else if (ready[i]) searchSlot(i, query(), token);
        }
        updateStatus();
    }

    private void clear(int slot) {
        ImageLoader.forget(slots[slot]);
        slots[slot].removeAllViews();
    }

    private void updateStatus() {
        boolean all = ready[0] && ready[1] && ready[2];
        String q = query();
        if (q.length() < 2) {
            status.setText(all ? "Type to search everything" : "Getting your library ready…");
            status.setVisibility(View.VISIBLE);
            return;
        }
        int total = found[0] + found[1] + found[2];
        if (!all) status.setText(total == 0 ? "Searching…" : "");
        else {
            boolean looking = false, cards = false;
            for (int i = 0; i < 3; i++) {
                looking |= shows(i) && (doneMask & (1 << i)) == 0;
                cards |= slots[i].getChildCount() > 0;
            }
            status.setText(total > 0 ? "" : !looking ? "No results for \"" + q + "\"" : cards ? "" : "Searching…");
        }
        status.setVisibility(status.getText().length() == 0 ? View.GONE : View.VISIBLE);
    }

    private void searchSlot(final int slot, final String q, final int t) { searchSlot(slot, q, t, false); }

    /** @param forceGrid "All" found results in only this section: show them as a full grid. */
    private void searchSlot(final int slot, final String q, final int t, final boolean forceGrid) {
        if (q.length() < 2 || !shows(slot)) return;
        final boolean asGrid = filter != 0 || forceGrid;
        final int max = asGrid ? GRID_MAX : MAX;
        final List<Item> all = Repo.cached(TYPES[slot], null);
        if (all == null) return;
        Async.runOn(MATCHER, new Async.Work<List<Item>>() {
            public List<Item> run() {
                if (t != token) return null; // you've typed more since: skip this one
                List<Item> from = Filters.searchItems(api, prefs, TYPES[slot], all), matched = new ArrayList<>();
                Last l;
                synchronized (last) { l = last[slot]; }
                List<Item> hits = Match.rank(l != null && l.all == from && Match.narrows(l.q, q) ? l.matched : from, q, max, new Match.Stale() {
                    public boolean stale() { return t != token; }
                }, matched);
                if (hits != null) synchronized (last) { last[slot] = new Last(from, q, matched); }
                return hits; // best matches first (see Match); hidden countries / languages left out
            }
        }, new Async.Done<List<Item>>() {
            public void done(final List<Item> hits, Exception e) {
                if (a.isFinishing() || t != token || hits == null) return;
                doneMask |= 1 << slot;
                clear(slot);
                found[slot] = hits.size();
                if (!hits.isEmpty()) {
                    Cards.Shape shape = slot == 0 ? Cards.Shape.CHANNEL : Cards.Shape.POSTER;
                    String heading = TITLES[slot] + "  ·  " + hits.size() + (hits.size() >= max ? "+" : "");
                    Cards.OnPick onPick = new Cards.OnPick() {
                        public void pick(Item it, View card) {
                            hideKeyboard();
                            Open.item(a, it, hits);
                        }
                    };
                    Cards.OnMenu onMenu = new Cards.OnMenu() {
                        public void menu(Item it, View card) { toggleFavMenu(it); }
                    };
                    // What fits on the screen now; the rest a few at a time once you've stopped typing
                    ImageLoader.forSearch = true;
                    LinearLayout box;
                    int first;
                    if (asGrid) {
                        box = Cards.grid(a, heading, new ArrayList<Item>(), shape, prefs, onPick, onMenu);
                        first = Math.min(hits.size(), ((int[]) box.getTag())[0] * (slot == 0 ? 6 : 4));
                        Cards.fillGrid(box, hits.subList(0, first), shape, prefs, onPick, onMenu);
                    } else {
                        first = Math.min(hits.size(), 5);
                        box = Cards.shelf(a, heading, hits.subList(0, first), shape, prefs, onPick, onMenu);
                    }
                    ImageLoader.forSearch = false;
                    slots[slot].addView(box);
                    more(box, asGrid, hits, first, shape, onPick, onMenu, t, 350);
                }
                updateStatus();
                if (filter == 0 && !forceGrid) {
                    if (!hits.isEmpty()) hitMask |= 1 << slot;
                    boolean allDone = true;
                    for (int k = 0; k < 3; k++) if (ready[k] && (doneMask & (1 << k)) == 0) allDone = false;
                    if (allDone && ready[0] && ready[1] && ready[2] && Integer.bitCount(hitMask) == 1) {
                        // Only one section had anything: lay it out as the full grid, like picking that section
                        searchSlot(Integer.numberOfTrailingZeros(hitMask), q, t, true);
                    }
                }
            }
        });
    }

    private void more(final LinearLayout box, final boolean grid, final List<Item> hits, final int from, final Cards.Shape shape,
                      final Cards.OnPick pick, final Cards.OnMenu menu, final int t, long wait) {
        if (from >= hits.size()) return;
        Async.MAIN.postDelayed(new Runnable() {
            public void run() {
                if (a.isFinishing() || t != token || box.getParent() == null) return;
                int to = Math.min(hits.size(), from + (grid ? ((int[]) box.getTag())[0] : 4));
                ImageLoader.forSearch = true;
                if (grid) Cards.fillGrid(box, hits.subList(from, to), shape, prefs, pick, menu);
                else Cards.fillShelf((LinearLayout) ((ViewGroup) box.getChildAt(1)).getChildAt(0), hits.subList(from, to), shape, prefs, pick, menu);
                ImageLoader.forSearch = false;
                more(box, grid, hits, to, shape, pick, menu, t, 30);
            }
        }, wait);
    }
}
