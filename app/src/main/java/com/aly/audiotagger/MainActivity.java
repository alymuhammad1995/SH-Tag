package com.aly.audiotagger;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.aly.audiotagger.core.TagData;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class MainActivity extends Activity {

    private static final int TAB_SONGS = 0, TAB_ALBUM = 1, TAB_ARTIST = 2, TAB_PLAYLISTS = 3, TAB_SETTINGS = 4;
    private int tab = TAB_SONGS;
    private int barInset;
    private final android.widget.ImageView[] tabIcons = new android.widget.ImageView[5];
    private final android.view.View[] tabPills = new android.view.View[5];
    private long playlistId;
    private String playlistName = "";
    private long originPlaylistId;
    private TextView coverStatus;
    private volatile boolean coverRunning;
    private volatile boolean coverStop;
    private TextView coverRunButton;
    private final java.util.List<AudioRepo.Item> playlistItems = new ArrayList<AudioRepo.Item>();
    private boolean batchOpen, folderMode;
    private boolean aboutOpen, errorsOpen;
    private LinearLayout lastCheckedRow;
    private int updateDialogTries;
    // Where to land after a rebuild: the same tab, and the same place down the page.
    private static int pendingTab = -1;
    private static int pendingScroll = -1;
    private ScrollView settingsScroll;
    private int originTab = TAB_SONGS;

    private FrameLayout content;
    private final TextView[] tabButtons = new TextView[5];

    // songs tab
    private ListView list;
    private EditText search;
    private TextView count;
    private LinearLayout emptyBox;
    private TextView emptySoundsHint;
    private int hiddenSounds;
    private int hiddenShort;
    private LinearLayout permCard, selectionBar;
    private TextView deviceFolders;
    private TextView permTitle, permBody, selCount;
    private Button permButton;
    private final List<AudioRepo.Item> all = new ArrayList<AudioRepo.Item>();
    private final List<AudioRepo.Item> shown = new ArrayList<AudioRepo.Item>();
    private final Set<String> selected = new LinkedHashSet<String>();
    private boolean selecting;
    private Adapter adapter;

    // Playback itself lives in PlaybackService, so the widgets and the notification can drive
    // it. The list only draws PlayerState and sends commands.
    private LinearLayout miniBar;
    private ImageView miniThumb, miniToggle;
    private TextView miniTitle, miniArtist;
    private final android.content.BroadcastReceiver playerReceiver = new android.content.BroadcastReceiver() {
        @Override
        public void onReceive(android.content.Context context, android.content.Intent intent) {
            refreshPlayUi();
        }
    };

    // batch tab
    private EditText bTitle, bArtist, bAlbum, bAlbumArtist, bGenre, bYear, bTrack, bComment, bDisc;
    private ImageView bCover;
    private TextView bCoverHint, bStatus, bCount, bResultText, bResultDetail;
    private LinearLayout bResultCard;
    private Button bApply;
    private final java.util.concurrent.atomic.AtomicBoolean bCancel = new java.util.concurrent.atomic.AtomicBoolean(false);
    private boolean bRunning;
    private byte[] bCoverBytes;
    private String bCoverMime;
    private boolean bRemoveCover;

    // settings tab
    private LinearLayout exList;
    private TextView minSizeInfo;
    private TextView recInfo;
    private int hiddenRecs;
    private final List<AudioRepo.Item> hiddenRecList = new ArrayList<AudioRepo.Item>();
    private TextView minSizeHint;
    private View sizeStepRow;
    private TextView sizeValue;
    private String quickFilter = "all";
    private String browseMode = "songs";
    private String openGroup;
    private final List<Group> groups = new ArrayList<Group>();
    private TextView groupBack, selBtn, navTitle, largeTitle, sortLabel;
    /** Which view of the library the chips are showing. */
    private String chipMode = "songs";
    private final java.util.Map<String, TextView> chips = new java.util.HashMap<String, TextView>();
    private int hiddenBySize;


    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(LocaleHelper.wrap(base));
    }

    private String s(int id) {
        return getString(id);
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Prefs.applyTheme(this);
        Fmt.SCALE = Prefs.textScale(this);
        Fmt.statusBar(this);
        setContentView(buildShell());
        UpdateScheduler.sync(this);
        checkOnOpen();
        int startTab = pendingTab >= 0 ? pendingTab : TAB_SONGS;
        showTab(startTab);
        final int restoreY = pendingScroll;
        pendingTab = -1;
        pendingScroll = -1;
        final String fromNotification = getIntent() == null ? null : getIntent().getStringExtra("update_tag");
        if (fromNotification != null && fromNotification.length() > 0) {
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(new Runnable() {
                public void run() {
                    updateDialogTries = 0;
                    showUpdateDialog(fromNotification);
                }
            }, 400);
        }
        if (restoreY > 0 && settingsScroll != null) {
            settingsScroll.post(new Runnable() {
                public void run() { settingsScroll.scrollTo(0, restoreY); }
            });
        }
        requestIfNeeded();
    }

    /**
     * One step back at a time: leave a group, leave selection, drop to the Songs tab,
     * and only then leave the app.
     */
    private void goBack() {
        int step = Nav.back(errorsOpen, aboutOpen, batchOpen,
                Nav.selectionActive(selecting, !selected.isEmpty()),
                playlistId != 0, openGroup != null, tab == TAB_SONGS);
        switch (step) {
            case Nav.CLOSE_ERRORS:
                errorsOpen = false;
                openAbout();
                return;
            case Nav.CLOSE_ABOUT:
                aboutOpen = false;
                showTab(TAB_SETTINGS);
                return;
            case Nav.CLOSE_BATCH:
                if (originPlaylistId != 0) openPlaylist(originPlaylistId);
                else showTab(originTab);
                return;
            case Nav.CLEAR_SELECTION:
                clearSelection();
                return;
            case Nav.LEAVE_PLAYLIST:
                showTab(TAB_PLAYLISTS);
                return;
            case Nav.CLOSE_GROUP:
                openGroup = null;
                filter(search == null ? "" : search.getText().toString());
                if (list != null) list.setSelection(0);
                return;
            case Nav.TO_SONGS:
                showTab(TAB_SONGS);
                return;
            default:
                finish();
        }
    }

    @Override
    public void onBackPressed() {
        goBack();
    }

    @Override
    protected void onPause() {
        super.onPause();
        try { unregisterReceiver(playerReceiver); } catch (Throwable ignored) {}
    }

    @Override
    protected void onDestroy() {
        try { unregisterReceiver(playerReceiver); } catch (Throwable ignored) {}
        super.onDestroy();
    }

    @Override
    protected void onResume() {
        super.onResume();
        try {
            registerReceiver(playerReceiver, new android.content.IntentFilter(PlaybackService.ACTION_STATE));
        } catch (Throwable ignored) {}
        PlayerState.load(this);
        refreshPlayUi();
        updatePermCard();
        if (hasRead()) load();
        if (tab == TAB_SETTINGS) refreshExclusions();
    }

    // ------------------------------------------------------------ shell

    private View buildShell() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Fmt.BG);
        root.setLayoutDirection(LocaleHelper.direction(this));

        content = new FrameLayout(this);
        content.setClipToPadding(false);
        root.addView(content, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        android.graphics.drawable.GradientDrawable capsule = new android.graphics.drawable.GradientDrawable();
        capsule.setShape(android.graphics.drawable.GradientDrawable.RECTANGLE);
        capsule.setColor(Fmt.DARK ? Fmt.CARD : 0xFFFFFFFF);
        capsule.setCornerRadius(Fmt.dp(this, 32));
        bar.setBackground(capsule);
        bar.setElevation(Fmt.dp(this, 8));
        String[] labels = {s(R.string.tab_library), s(R.string.tab_player), s(R.string.tab_settings)};
        int[] icons = {R.drawable.ic_tab_songs, R.drawable.ic_note, R.drawable.ic_tab_settings};
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER_HORIZONTAL);

            FrameLayout holder = new FrameLayout(this);
            holder.setLayoutDirection(LocaleHelper.direction(this));
            android.widget.ImageView ic = new android.widget.ImageView(this);
            ic.setImageResource(icons[i]);
            FrameLayout.LayoutParams icp = new FrameLayout.LayoutParams(Fmt.dp(this, 22), Fmt.dp(this, 22));
            icp.gravity = Gravity.CENTER;
            holder.addView(ic, icp);
            tabPills[i] = holder;
            LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(Fmt.dp(this, 40), Fmt.dp(this, 28));
            item.addView(holder, hlp);

            TextView label = Fmt.text(this, labels[i], 11, Fmt.MUTED, false);
            label.setGravity(Gravity.CENTER);
            label.setPadding(0, Fmt.dp(this, 2), 0, 0);
            item.addView(label);
            tabIcons[i] = ic;
            tabButtons[i] = label;
            item.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    // The player is a screen of its own, not a page under the bar.
                    if (idx == 1) { openPlayer(); return; }
                    showTab(idx == 2 ? TAB_SETTINGS : TAB_SONGS);
                }
            });
            Fmt.pressable(item);
            bar.addView(item, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Fmt.dp(this, 64));
        blp.gravity = Gravity.BOTTOM;
        blp.setMargins(Fmt.dp(this, 16), 0, Fmt.dp(this, 16), Fmt.dp(this, 12));
        root.addView(bar, blp);
        barInset = Fmt.dp(this, 64) + Fmt.dp(this, 12);
        content.setPadding(0, 0, 0, barInset);
        // The bar clears the gesture bar and the list starts under the status bar, by the real
        // insets rather than a guess at the navigation bar height.
        final LinearLayout theBar = bar;
        Fmt.goEdgeToEdge(this);
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            public android.view.WindowInsets onApplyWindowInsets(View v, android.view.WindowInsets in) {
                int[] ins = Fmt.bars(v, in);
                v.setPadding(ins[0], ins[1], ins[2], 0);
                FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) theBar.getLayoutParams();
                lp.setMargins(Fmt.dp(MainActivity.this, 16), 0, Fmt.dp(MainActivity.this, 16),
                        Fmt.dp(MainActivity.this, 12) + ins[3]);
                theBar.setLayoutParams(lp);
                barInset = Fmt.dp(MainActivity.this, 64) + Fmt.dp(MainActivity.this, 12) + ins[3];
                content.setPadding(0, 0, 0, barInset);
                return in;
            }
        });
        root.requestApplyInsets();

        // Now playing, floating just above the tab bar so it follows the song across the tabs.
        miniBar = new LinearLayout(this);
        miniBar.setOrientation(LinearLayout.HORIZONTAL);
        miniBar.setGravity(Gravity.CENTER_VERTICAL);
        miniBar.setLayoutDirection(LocaleHelper.direction(this));
        android.graphics.drawable.GradientDrawable miniBg = new android.graphics.drawable.GradientDrawable();
        miniBg.setShape(android.graphics.drawable.GradientDrawable.RECTANGLE);
        miniBg.setColor(Fmt.CARD);
        miniBg.setCornerRadius(Fmt.dp(this, 24));
        miniBar.setBackground(miniBg);
        miniBar.setElevation(Fmt.dp(this, 10));
        int mpad = Fmt.dp(this, 10);
        miniBar.setPadding(mpad, mpad, mpad, mpad);

        miniThumb = new ImageView(this);
        miniThumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        miniThumb.setBackground(Fmt.round(Fmt.CHIP, 8, this));
        LinearLayout.LayoutParams mtp = new LinearLayout.LayoutParams(Fmt.dp(this, 36), Fmt.dp(this, 36));
        mtp.setMarginEnd(Fmt.dp(this, 10));
        miniBar.addView(miniThumb, mtp);

        LinearLayout miniCol = new LinearLayout(this);
        miniCol.setOrientation(LinearLayout.VERTICAL);
        int miniStart = LocaleHelper.isRtl(this) ? Gravity.RIGHT : Gravity.LEFT;
        miniTitle = Fmt.text(this, "", 13, Fmt.TEXT, true);
        miniTitle.setMaxLines(1);
        miniTitle.setGravity(miniStart);
        miniTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        miniCol.addView(miniTitle);
        miniArtist = Fmt.text(this, "", 11, Fmt.MUTED, false);
        miniArtist.setMaxLines(1);
        miniArtist.setGravity(miniStart);
        miniArtist.setEllipsize(android.text.TextUtils.TruncateAt.END);
        miniCol.addView(miniArtist);
        miniBar.addView(miniCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        // The white rounded play button from the image, the same shape as the player's.
        miniToggle = new ImageView(this);
        miniToggle.setImageResource(R.drawable.ic_pause_solid);
        miniToggle.setColorFilter(0xFF0A0A0B);
        miniToggle.setBackground(Fmt.round(0xFFFFFFFF, 12, this));
        miniToggle.setPadding(Fmt.dp(this, 10), Fmt.dp(this, 10), Fmt.dp(this, 10), Fmt.dp(this, 10));
        miniToggle.setContentDescription(s(R.string.play_pause));
        miniToggle.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { togglePlayPause(); }
        });
        LinearLayout.LayoutParams mtgp = new LinearLayout.LayoutParams(Fmt.dp(this, 42), Fmt.dp(this, 42));
        mtgp.setMarginStart(Fmt.dp(this, 6));
        miniBar.addView(miniToggle, mtgp);

        TextView miniClose = Fmt.text(this, "\u2715", 15, Fmt.MUTED, false);
        miniClose.setGravity(Gravity.CENTER);
        miniClose.setContentDescription(s(R.string.close_player));
        miniClose.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { stopPlayer(); }
        });
        miniBar.addView(miniClose, new LinearLayout.LayoutParams(Fmt.dp(this, 36), Fmt.dp(this, 36)));

        miniBar.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openPlayer(); }
        });
        Fmt.pressable(miniBar);
        miniBar.setVisibility(View.GONE);
        FrameLayout.LayoutParams mbp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mbp.gravity = Gravity.BOTTOM;
        mbp.setMargins(Fmt.dp(this, 16), 0, Fmt.dp(this, 16), barInset + Fmt.dp(this, 8));
        root.addView(miniBar, mbp);

        root.setFocusableInTouchMode(true);
        root.requestFocus();
        return root;
    }

    /** Height of the system navigation bar, so the floating bar clears it. */
    private int navBarHeight() {
        int id = getResources().getIdentifier("navigation_bar_height", "dimen", "android");
        return id > 0 ? getResources().getDimensionPixelSize(id) : Fmt.dp(this, 24);
    }

    private void showTab(int idx) {
        tab = idx;
        aboutOpen = false;
        errorsOpen = false;
        batchOpen = false;
        openGroup = null;
        playlistId = 0;
        playlistItems.clear();
        if (idx == TAB_ALBUM) browseMode = "album";
        else if (idx == TAB_ARTIST) browseMode = "artist";
        else if (idx == TAB_SONGS) browseMode = folderMode ? "folder" : "songs";
        showTabTint(tab == TAB_SETTINGS ? 2 : 0);
        content.removeAllViews();
        if (idx == TAB_PLAYLISTS) {
            content.addView(buildPlaylistsTab(), new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            return;
        }
        if (idx == TAB_SETTINGS) {
            // الضبط is a screen of its own now: one page per section, reached from the bar.
            // The tab index stays where it was, so back returns to the list he left.
            try {
                startActivity(new Intent(this, SettingsActivity.class));
            } catch (Throwable ignored) {
            }
            return;
        }
        content.addView(buildListTab(), new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        updatePermCard();
        if (hasRead()) load();
    }

    /** Batch is a screen pushed from a selection, not a tab; it remembers where it came from. */
    private void showBatch() {
        if (selected.isEmpty()) return;
        batchOpen = true;
        originTab = tab;
        originPlaylistId = playlistId;
        content.removeAllViews();
        content.addView(buildBatchTab(), new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        // It is a pushed screen, not a tab: nothing under it should look selected.
        showTabTint(-1);
        refreshBatchCount();
        prefillBatch();
    }

    /**
     * Fills the batch form from the selection: a field every file agrees on is shown, a field
     * they disagree on is left empty and marked as mixed, so a blank box always means "nothing
     * to show" rather than "nobody looked".
     */
    private void prefillBatch() {
        if (selected.isEmpty() || bTitle == null) return;
        final java.util.List<String> paths = new ArrayList<String>(selected);
        final int cap = Math.min(paths.size(), 50);
        if (bStatus != null) bStatus.setText(s(R.string.batch_reading));
        new Thread(new Runnable() {
            public void run() {
                final BatchPrefill.Result r = new BatchPrefill.Result();
                for (int i = 0; i < cap; i++) {
                    try {
                        BatchPrefill.add(r, com.aly.audiotagger.core.TagEngine.read(new java.io.File(paths.get(i))));
                    } catch (Throwable ignored) {
                    }
                }
                runOnUiThread(new Runnable() {
                    public void run() {
                        EditText[] boxes = {bTitle, bArtist, bAlbum, bAlbumArtist, bGenre, bYear, bTrack, bComment, bDisc};
                        for (int k = 0; k < boxes.length; k++) {
                            EditText box = boxes[k];
                            if (box == null) continue;
                            if (r.mixed[k]) {
                                box.setText("");
                                box.setHint(s(R.string.batch_mixed));
                            } else {
                                box.setText(r.shared[k] == null ? "" : r.shared[k]);
                                box.setHint("");
                            }
                            Fonts.apply(box, box.getText(), 0);
                        }
                        if (bStatus != null) bStatus.setText(r.files == 0 ? "" : s(R.string.batch_prefilled));
                    }
                });
            }
        }).start();
    }

    /** Names the rules that actually emptied the list, so the empty box is never vague. */
    private String emptyReasons() {
        StringBuilder sb = new StringBuilder();
        if (hiddenSounds > 0 && Prefs.skipSounds(this)) sb.append(s(R.string.empty_rule_sounds));
        if (hiddenShort > 0 && Prefs.skipShort(this)) {
            if (sb.length() > 0) sb.append(s(R.string.rule_join));
            sb.append(s(R.string.empty_rule_short));
        }
        if (hiddenBySize > 0 && Prefs.minSizeOn(this)) {
            if (sb.length() > 0) sb.append(s(R.string.rule_join));
            sb.append(s(R.string.empty_rule_size));
        }
        return sb.toString();
    }

    private int emptyTextRes() {
        if (playlistId != 0) return R.string.playlist_empty;
        if ("album".equals(browseMode)) return R.string.empty_albums;
        if ("artist".equals(browseMode)) return R.string.empty_artists;
        return R.string.empty_none;
    }

    private int listTitleRes() {
        if ("album".equals(browseMode)) return R.string.tab_album;
        if ("artist".equals(browseMode)) return R.string.tab_artist;
        if ("folder".equals(browseMode)) return R.string.tab_folders;
        // The main list carries the app's own name, as the image has it.
        return R.string.app_name;
    }



    /**
     * Fetches one cover per album for the current selection: three lookups at a time, a hard
     * ceiling on the run, a live progress line, and a stop that only stops new work.
     */
    private void fetchBatchCovers(final TextView button) {
        if (selected.isEmpty()) {
            Toast.makeText(this, s(R.string.pick_files_first), Toast.LENGTH_SHORT).show();
            return;
        }
        coverRunButton = button;
        if (askWriteAll(itemsFor(new ArrayList<String>(selected)), REQ_WRITE_COVERS)) return;
        fetchBatchCoversNow(button);
    }

    private void fetchBatchCoversNow(final TextView button) {
        final java.util.List<String> paths = new ArrayList<String>(selected);
        coverRunning = true;
        coverStop = false;
        if (button != null) button.setText(s(R.string.fetch_stop));
        if (coverStatus != null) coverStatus.setText(s(R.string.fetch_running));

        final java.util.LinkedHashMap<String, java.util.List<AudioRepo.Item>> groups =
                new java.util.LinkedHashMap<String, java.util.List<AudioRepo.Item>>();
        for (AudioRepo.Item it : all) {
            if (!paths.contains(it.path) || it.hasCover) continue;
            String key = CoverFetch.albumKey(it.artist, it.album);
            java.util.List<AudioRepo.Item> g = groups.get(key);
            if (g == null) { g = new ArrayList<AudioRepo.Item>(); groups.put(key, g); }
            g.add(it);
        }
        if (groups.isEmpty()) {
            coverRunning = false;
            if (button != null) button.setText(s(R.string.fetch_covers));
            if (coverStatus != null) coverStatus.setText(s(R.string.fetch_covers_hint));
            return;
        }
        final long deadline = System.currentTimeMillis() + 90000L;
        final java.util.concurrent.atomic.AtomicInteger albums = new java.util.concurrent.atomic.AtomicInteger();
        final java.util.concurrent.atomic.AtomicInteger covered = new java.util.concurrent.atomic.AtomicInteger();
        final java.util.concurrent.atomic.AtomicInteger missed = new java.util.concurrent.atomic.AtomicInteger();
        final java.util.concurrent.atomic.AtomicInteger pending = new java.util.concurrent.atomic.AtomicInteger(groups.size());
        final java.util.concurrent.atomic.AtomicInteger writeFailed = new java.util.concurrent.atomic.AtomicInteger();
        final java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(3);

        for (final java.util.List<AudioRepo.Item> group : groups.values()) {
            pool.execute(new Runnable() {
                public void run() {
                    try {
                        if (coverStop || System.currentTimeMillis() > deadline) return;
                        AudioRepo.Item first = group.get(0);
                        CoverFetch.Hit hit = CoverFetch.resolve(MainActivity.this, first.artist, first.album, first.title);
                        albums.incrementAndGet();
                        if (hit.image == null) { missed.incrementAndGet(); return; }
                        for (AudioRepo.Item it : group) {
                            if (coverStop) break;
                            try {
                                java.io.File f = new java.io.File(it.path);
                                Uri row = FileIo.rowUri(MainActivity.this, it.path);
                                boolean direct = FileIo.canWriteByPath(it.path) && row == null;
                                com.aly.audiotagger.core.TagData want = new com.aly.audiotagger.core.TagData();
                                want.partial = true;
                                want.cover = hit.image;
                                want.coverMime = CoverFetch.mimeOf(hit.image);
                                java.io.File work = direct ? f : FileIo.copyOut(MainActivity.this, it.path, row);
                                BackupStore.save(MainActivity.this, f);
                                com.aly.audiotagger.core.TagEngine.Result res =
                                        com.aly.audiotagger.core.TagEngine.write(work, want);
                                if (!direct) {
                                    FileIo.copyBack(MainActivity.this, work, it.path, row);
                                    FileIo.deleteQuiet(work);
                                }
                                if (row != null && !res.changes.isEmpty()) FileIo.updateRow(MainActivity.this, row, res.after);
                                MediaRefresh.scan(MainActivity.this, it.path);
                                covered.incrementAndGet();
                            } catch (Throwable t) {
                                // A file that refused the write is not the same as an album with
                                // no cover, so it is counted and named on its own.
                                writeFailed.incrementAndGet();
                                int cut = it.path.lastIndexOf('/');
                                ErrorLog.add(MainActivity.this, s(R.string.screen_cover),
                                        (cut < 0 ? it.path : it.path.substring(cut + 1)) + ": " + BatchRunner.shortError(t));
                            }
                        }
                    } finally {
                        final int left = pending.decrementAndGet();
                        runOnUiThread(new Runnable() {
                            public void run() {
                                if (coverStatus != null && coverRunning) {
                                    coverStatus.setText(getString(R.string.fetch_progress, covered.get(), left));
                                }
                                if (left == 0) finishCoverRun(button, albums.get(), covered.get(), missed.get(), writeFailed.get(), coverStop);
                            }
                        });
                    }
                }
            });
        }
        pool.shutdown();
    }

    private void finishCoverRun(TextView button, int albums, int covered, int missed, int failed, boolean stopped) {
        coverRunning = false;
        coverStop = false;
        if (button != null) button.setText(s(R.string.fetch_covers));
        String line = getString(R.string.fetch_done, albums, covered, missed);
        if (failed > 0) line = line + " " + getString(R.string.fetch_write_failed, failed);
        if (coverStatus != null) {
            coverStatus.setText(stopped ? getString(R.string.fetch_stopped) + " " + line : line);
        }
        if (missed > 0) {
            ErrorLog.add(this, s(R.string.screen_cover), getString(R.string.log_cover_missed, missed));
        }
        if (hasRead()) reload();
    }

    // ------------------------------------------------------------ playlists

    private View buildPlaylistsTab() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Fmt.BG);
        root.addView(playlistListBar());

        ScrollView sc = new ScrollView(this);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.addView(header(s(R.string.tab_playlists), s(R.string.playlists_sub)));
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, 0, 0, Fmt.dp(this, 24));

        java.util.List<Playlists.P> lists = Playlists.all(this);
        if (lists.isEmpty()) {
            LinearLayout empty = new LinearLayout(this);
            empty.setOrientation(LinearLayout.VERTICAL);
            empty.setGravity(Gravity.CENTER_HORIZONTAL);
            empty.setPadding(0, Fmt.dp(this, 40), 0, Fmt.dp(this, 24));
            android.widget.ImageView ic = new android.widget.ImageView(this);
            ic.setImageResource(R.drawable.ic_tab_playlists);
            ic.setColorFilter(Fmt.MUTED);
            empty.addView(ic, new LinearLayout.LayoutParams(Fmt.dp(this, 32), Fmt.dp(this, 32)));
            TextView none = Fmt.text(this, s(R.string.playlists_empty), 15, Fmt.TEXT, true);
            none.setGravity(Gravity.CENTER);
            none.setPadding(0, Fmt.dp(this, 10), 0, Fmt.dp(this, 14));
            empty.addView(none);
            TextView make = Fmt.text(this, s(R.string.new_playlist), 13, 0xFFFFFFFF, true);
            make.setGravity(Gravity.CENTER);
            make.setPadding(Fmt.dp(this, 20), Fmt.dp(this, 10), Fmt.dp(this, 20), Fmt.dp(this, 10));
            make.setBackground(Fmt.round(Fmt.PRIMARY, 12, this));
            make.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { showPlaylistNameDialog(0); }
            });
            empty.addView(make);
            body.addView(empty);
        } else {
            for (final Playlists.P p : lists) {
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(Fmt.dp(this, 16), Fmt.dp(this, 10), Fmt.dp(this, 16), Fmt.dp(this, 10));
                row.addView(playlistCover(p.id, 52), new LinearLayout.LayoutParams(Fmt.dp(this, 52), Fmt.dp(this, 52)));
                LinearLayout col = new LinearLayout(this);
                col.setOrientation(LinearLayout.VERTICAL);
                TextView name = Fmt.text(this, p.name, 15, Fmt.TEXT, true);
                name.setGravity(LocaleHelper.isRtl(this) ? Gravity.RIGHT : Gravity.LEFT);
                name.setSingleLine(true);
                name.setEllipsize(android.text.TextUtils.TruncateAt.END);
                col.addView(name);
                int n = visiblePlaylistCount(p.id);
                TextView sub = Fmt.text(this, getResources().getQuantityString(R.plurals.group_tracks, n, n), 13, Fmt.MUTED, false);
                sub.setGravity(LocaleHelper.isRtl(this) ? Gravity.RIGHT : Gravity.LEFT);
                sub.setPadding(0, Fmt.dp(this, 2), 0, 0);
                col.addView(sub);
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                clp.setMarginStart(Fmt.dp(this, 12));
                row.addView(col, clp);
                android.widget.ImageView chev = new android.widget.ImageView(this);
                chev.setImageResource(LocaleHelper.isRtl(this) ? R.drawable.ic_chevron_left : R.drawable.ic_chevron_right);
                chev.setColorFilter(Fmt.MUTED);
                row.addView(chev, new LinearLayout.LayoutParams(Fmt.dp(this, 18), Fmt.dp(this, 18)));
                row.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) { openPlaylist(p.id); }
                });
                Fmt.pressable(row);
                body.addView(row);
                View line = new View(this);
                line.setBackgroundColor(Fmt.LINE);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1);
                lp.setMarginStart(Fmt.dp(this, 80));
                body.addView(line, lp);
            }
        }
        page.addView(body);
        sc.addView(page);
        root.addView(sc, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return root;
    }

    /** Simple top bar for the playlists tab: title plus a new-playlist button. */
    private FrameLayout playlistListBar() {
        FrameLayout wrap = new FrameLayout(this);
        wrap.setBackgroundColor(Fmt.BG);
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        int p = Fmt.dp(this, 16);
        bar.setPadding(p, Fmt.dp(this, 6), p, Fmt.dp(this, 6));
        TextView title = Fmt.text(this, s(R.string.tab_playlists), 34, Fmt.TEXT, true);
        bar.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        android.widget.ImageButton add = new android.widget.ImageButton(this);
        add.setImageResource(R.drawable.ic_plus);
        add.setColorFilter(Fmt.PRIMARY);
        add.setBackgroundColor(0x00000000);
        add.setPadding(Fmt.dp(this, 8), Fmt.dp(this, 8), Fmt.dp(this, 8), Fmt.dp(this, 8));
        add.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showPlaylistNameDialog(0); }
        });
        bar.addView(add, new LinearLayout.LayoutParams(Fmt.dp(this, 48), Fmt.dp(this, 48)));
        wrap.addView(bar);
        return wrap;
    }

    /** Inside a playlist: back chevron, the playlist name, and a menu for rename and delete. */
    private FrameLayout playlistBar() {
        FrameLayout wrap = new FrameLayout(this);
        wrap.setBackgroundColor(Fmt.BG);
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        int p = Fmt.dp(this, 12);
        bar.setPadding(p, Fmt.dp(this, 6), p, Fmt.dp(this, 6));
        android.widget.ImageView back = new android.widget.ImageView(this);
        back.setImageResource(LocaleHelper.isRtl(this) ? R.drawable.ic_chevron_right : R.drawable.ic_chevron_left);
        back.setColorFilter(Fmt.PRIMARY);
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { goBack(); }
        });
        back.setPadding(Fmt.dp(this, 14), Fmt.dp(this, 14), Fmt.dp(this, 14), Fmt.dp(this, 14));
        bar.addView(back, new LinearLayout.LayoutParams(Fmt.dp(this, 48), Fmt.dp(this, 48)));
        TextView title = Fmt.text(this, playlistName, 22, Fmt.TEXT, true);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.setMarginStart(Fmt.dp(this, 10));
        bar.addView(title, tlp);
        android.widget.ImageButton menu = new android.widget.ImageButton(this);
        menu.setImageResource(R.drawable.ic_more);
        menu.setColorFilter(Fmt.PRIMARY);
        menu.setBackgroundColor(0x00000000);
        menu.setPadding(Fmt.dp(this, 8), Fmt.dp(this, 8), Fmt.dp(this, 8), Fmt.dp(this, 8));
        menu.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showPlaylistMenu(); }
        });
        bar.addView(menu, new LinearLayout.LayoutParams(Fmt.dp(this, 48), Fmt.dp(this, 48)));
        wrap.addView(bar);
        return wrap;
    }

    /**
     * Android 11 and up hands out write access to someone else's music file through the
     * system's own dialog, and that dialog takes a whole collection at once. Asking for the
     * run's files here is what makes a batch save and a cover run possible at all.
     */
    private boolean askWriteAll(java.util.List<AudioRepo.Item> items, int req) {
        if (Build.VERSION.SDK_INT < 30) return false;
        java.util.ArrayList<Uri> rows = new java.util.ArrayList<Uri>();
        for (AudioRepo.Item it : items) {
            if (it != null && it.id > 0) {
                rows.add(android.content.ContentUris.withAppendedId(
                        android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, it.id));
            }
        }
        if (rows.isEmpty()) return false;
        try {
            android.app.PendingIntent pi = android.provider.MediaStore.createWriteRequest(getContentResolver(), rows);
            startIntentSenderForResult(pi.getIntentSender(), req, null, 0, 0, 0);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private java.util.List<AudioRepo.Item> itemsFor(java.util.List<String> paths) {
        java.util.List<AudioRepo.Item> out = new ArrayList<AudioRepo.Item>();
        for (String p : paths) {
            for (AudioRepo.Item it : all) {
                if (it.path.equals(p)) { out.add(it); break; }
            }
        }
        return out;
    }

    private void openPlaylist(long id) {
        Playlists.P p = Playlists.byId(this, id);
        if (p == null) { showTab(TAB_PLAYLISTS); return; }
        playlistId = id;
        playlistName = p.name;
        tab = TAB_PLAYLISTS;
        batchOpen = false;
        openGroup = null;
        selecting = false;
        selected.clear();
        browseMode = "songs";
        Playlists.prune(this, id);
        rebuildPlaylistItems();
        content.removeAllViews();
        content.addView(buildListTab(), new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        filter("");
        showTabTint(TAB_PLAYLISTS);
        if (!hasRead()) requestIfNeeded();
    }

    /** The playlist's songs in their stored order, limited to what the library shows. */
    private void rebuildPlaylistItems() {
        playlistItems.clear();
        if (playlistId == 0) return;
        for (String path : Playlists.items(this, playlistId)) {
            for (AudioRepo.Item it : all) {
                if (it.path.equals(path)) { playlistItems.add(it); break; }
            }
        }
    }

    private int visiblePlaylistCount(long id) {
        int n = 0;
        for (String path : Playlists.items(this, id)) {
            for (AudioRepo.Item it : all) {
                if (it.path.equals(path)) { n++; break; }
            }
        }
        return n;
    }

    /** Up to four album covers in a 2x2 mosaic, or a note tile when there are none. */
    private View playlistCover(long id, int sizeDp) {
        int side = Fmt.dp(this, sizeDp);
        FrameLayout tile = new FrameLayout(this);
        tile.setBackground(Fmt.round(Fmt.CHIP, 8, this));
        java.util.List<AudioRepo.Item> withCover = new ArrayList<AudioRepo.Item>();
        for (String path : Playlists.items(this, id)) {
            for (AudioRepo.Item it : all) {
                if (it.path.equals(path) && it.hasCover) { withCover.add(it); break; }
            }
            if (withCover.size() == 4) break;
        }
        if (withCover.isEmpty()) {
            android.widget.ImageView ic = new android.widget.ImageView(this);
            ic.setImageResource(R.drawable.ic_tab_playlists);
            ic.setColorFilter(Fmt.MUTED);
            int pad = side / 4;
            ic.setPadding(pad, pad, pad, pad);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(side, side);
            lp.gravity = Gravity.CENTER;
            tile.addView(ic, lp);
            return tile;
        }
        int half = side / 2;
        for (int i = 0; i < withCover.size(); i++) {
            android.widget.ImageView iv = new android.widget.ImageView(this);
            iv.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                    withCover.size() == 1 ? side : half, withCover.size() == 1 ? side : half);
            lp.leftMargin = (i % 2) * half;
            lp.topMargin = (i / 2) * half;
            tile.addView(iv, lp);
            Thumbs.load(withCover.get(i), iv, half);
        }
        return tile;
    }

    private void showPlaylistNameDialog(final long editingId) {
        final android.widget.EditText input = new android.widget.EditText(this);
        input.setHint(s(R.string.playlist_name_hint));
        input.setSingleLine(true);
        if (editingId != 0) input.setText(playlistName);
        int pad = Fmt.dp(this, 16);
        LinearLayout box = new LinearLayout(this);
        box.setPadding(pad, Fmt.dp(this, 8), pad, 0);
        box.addView(input);
        final android.app.AlertDialog dlg = new android.app.AlertDialog.Builder(this)
                .setTitle(s(editingId == 0 ? R.string.new_playlist : R.string.playlist_rename))
                .setView(box)
                .setNegativeButton(s(R.string.cancel), null)
                .setPositiveButton(s(R.string.ok), null)
                .create();
        dlg.show();
        tintDialog(dlg);
        dlg.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                String name = input.getText().toString().trim();
                if (name.length() == 0) {
                    Toast.makeText(MainActivity.this, s(R.string.playlist_name_required), Toast.LENGTH_SHORT).show();
                    return;
                }
                if (Playlists.exists(MainActivity.this, name, editingId)) {
                    Toast.makeText(MainActivity.this, s(R.string.playlist_exists), Toast.LENGTH_SHORT).show();
                    return;
                }
                if (editingId == 0) {
                    long id = Playlists.create(MainActivity.this, name);
                    dlg.dismiss();
                    showTab(TAB_PLAYLISTS);
                    if (id > 0) openPlaylist(id);
                } else {
                    Playlists.rename(MainActivity.this, editingId, name);
                    playlistName = name;
                    dlg.dismiss();
                    openPlaylist(editingId);
                }
            }
        });
    }

    private void showPlaylistMenu() {
        final Sheet.Handle h = Sheet.open(this, playlistName);
        TextView rename = Fmt.text(this, s(R.string.playlist_rename), Fmt.T_SUB, Fmt.PRIMARY, true);
        rename.setPadding(0, Fmt.dp(this, 14), 0, Fmt.dp(this, 14));
        rename.setMinimumHeight(Fmt.dp(this, 48));
        Fmt.pressable(rename);
        rename.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { h.dismiss(); showPlaylistNameDialog(playlistId); }
        });
        h.add(rename);
        TextView del = Fmt.text(this, s(R.string.playlist_delete), Fmt.T_SUB, Fmt.PRIMARY, true);
        del.setPadding(0, Fmt.dp(this, 14), 0, Fmt.dp(this, 14));
        del.setMinimumHeight(Fmt.dp(this, 48));
        Fmt.pressable(del);
        del.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { h.dismiss(); confirmDeletePlaylist(); }
        });
        h.add(del);
        h.dialog.show();
    }

    private void confirmDeletePlaylist() {
        final long id = playlistId;
        int n = Playlists.count(this, id);
        new android.app.AlertDialog.Builder(this)
                .setTitle(s(R.string.playlist_delete))
                .setMessage(getString(R.string.playlist_delete_confirm, n))
                .setNegativeButton(s(R.string.cancel), null)
                .setPositiveButton(s(R.string.delete_word), new android.content.DialogInterface.OnClickListener() {
                    public void onClick(android.content.DialogInterface d, int w) {
                        Playlists.delete(MainActivity.this, id);
                        showTab(TAB_PLAYLISTS);
                    }
                })
                .show();
    }

    /** Long press inside a playlist: move the song up or down, or take it out of the list. */
    private void showPlaylistRowSheet(final AudioRepo.Item it) {
        final Sheet.Handle h = Sheet.open(this, it.title);
        TextView up = Fmt.text(this, s(R.string.move_up), Fmt.T_SUB, Fmt.PRIMARY, true);
        up.setPadding(0, Fmt.dp(this, 14), 0, Fmt.dp(this, 14));
        up.setMinimumHeight(Fmt.dp(this, 48));
        Fmt.pressable(up);
        up.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                h.dismiss();
                int at = indexInPlaylist(it.path);
                Playlists.move(MainActivity.this, playlistId, at, at - 1);
                rebuildPlaylistItems();
                filter(search == null ? "" : search.getText().toString());
            }
        });
        h.add(up);
        TextView down = Fmt.text(this, s(R.string.move_down), Fmt.T_SUB, Fmt.PRIMARY, true);
        down.setPadding(0, Fmt.dp(this, 14), 0, Fmt.dp(this, 14));
        down.setMinimumHeight(Fmt.dp(this, 48));
        Fmt.pressable(down);
        down.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                h.dismiss();
                int at = indexInPlaylist(it.path);
                Playlists.move(MainActivity.this, playlistId, at, at + 1);
                rebuildPlaylistItems();
                filter(search == null ? "" : search.getText().toString());
            }
        });
        h.add(down);
        TextView rm = Fmt.text(this, s(R.string.playlist_remove_song), Fmt.T_SUB, Fmt.PRIMARY, true);
        rm.setPadding(0, Fmt.dp(this, 14), 0, Fmt.dp(this, 14));
        rm.setMinimumHeight(Fmt.dp(this, 48));
        Fmt.pressable(rm);
        rm.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                h.dismiss();
                new android.app.AlertDialog.Builder(MainActivity.this)
                        .setTitle(s(R.string.playlist_remove_song))
                        .setMessage(getString(R.string.playlist_remove_confirm, it.title))
                        .setNegativeButton(s(R.string.cancel), null)
                        .setPositiveButton(s(R.string.delete_word), new android.content.DialogInterface.OnClickListener() {
                            public void onClick(android.content.DialogInterface d, int w) {
                                Playlists.remove(MainActivity.this, playlistId, it.path);
                                rebuildPlaylistItems();
                                filter(search == null ? "" : search.getText().toString());
                            }
                        })
                        .show();
            }
        });
        h.add(rm);
        h.dialog.show();
    }

    private int indexInPlaylist(String path) {
        java.util.List<String> paths = Playlists.items(this, playlistId);
        for (int i = 0; i < paths.size(); i++) if (paths.get(i).equals(path)) return i;
        return -1;
    }

    /** Adds the current selection to a playlist, or to a brand new one. */
    private void showAddToPlaylist() {
        if (selected.isEmpty()) return;
        final java.util.List<String> paths = new ArrayList<String>(selected);
        final Sheet.Handle h = Sheet.open(this, s(R.string.add_to_playlist));
        TextView countLine = Fmt.text(this, getResources().getQuantityString(R.plurals.selected_count, paths.size(), paths.size()),
                Fmt.T_FOOT, Fmt.MUTED, false);
        countLine.setPadding(0, 0, 0, Fmt.dp(this, 8));
        h.body.addView(countLine);
        java.util.List<Playlists.P> lists = Playlists.all(this);
        if (lists.isEmpty()) {
            TextView none = Fmt.text(this, s(R.string.playlist_none), Fmt.T_FOOT, Fmt.MUTED, false);
            none.setPadding(0, Fmt.dp(this, 8), 0, Fmt.dp(this, 8));
            h.body.addView(none);
        }
        for (final Playlists.P p : lists) {
            LinearLayout row = Sheet.row(this, null, p.name,
                    getResources().getQuantityString(R.plurals.group_tracks, Playlists.count(this, p.id), Playlists.count(this, p.id)), null);
            row.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    int added = Playlists.add(MainActivity.this, p.id, paths);
                    h.dismiss();
                    Toast.makeText(MainActivity.this, getString(R.string.playlist_added, added), Toast.LENGTH_SHORT).show();
                    clearSelection();
                    if (playlistId == p.id) { rebuildPlaylistItems(); filter(""); }
                }
            });
            h.add(row);
        }
        TextView make = Fmt.text(this, s(R.string.new_playlist), Fmt.T_SUB, Fmt.PRIMARY, true);
        make.setPadding(0, Fmt.dp(this, 14), 0, Fmt.dp(this, 14));
        make.setMinimumHeight(Fmt.dp(this, 48));
        Fmt.pressable(make);
        make.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                h.dismiss();
                final android.widget.EditText input = new android.widget.EditText(MainActivity.this);
                input.setHint(s(R.string.playlist_name_hint));
                int pad = Fmt.dp(MainActivity.this, 16);
                LinearLayout box = new LinearLayout(MainActivity.this);
                box.setPadding(pad, Fmt.dp(MainActivity.this, 8), pad, 0);
                box.addView(input);
                final android.app.AlertDialog dlg = new android.app.AlertDialog.Builder(MainActivity.this)
                        .setTitle(s(R.string.new_playlist))
                        .setView(box)
                        .setNegativeButton(s(R.string.cancel), null)
                        .setPositiveButton(s(R.string.ok), null)
                        .create();
                dlg.show();
                tintDialog(dlg);
                dlg.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v2) {
                        String name = input.getText().toString().trim();
                        if (name.length() == 0) {
                            Toast.makeText(MainActivity.this, s(R.string.playlist_name_required), Toast.LENGTH_SHORT).show();
                            return;
                        }
                        if (Playlists.exists(MainActivity.this, name, 0)) {
                            Toast.makeText(MainActivity.this, s(R.string.playlist_exists), Toast.LENGTH_SHORT).show();
                            return;
                        }
                        long id = Playlists.create(MainActivity.this, name);
                        if (id > 0) {
                            int added = Playlists.add(MainActivity.this, id, paths);
                            Toast.makeText(MainActivity.this, getString(R.string.playlist_added, added), Toast.LENGTH_SHORT).show();
                        }
                        dlg.dismiss();
                        clearSelection();
                        showTab(TAB_PLAYLISTS);
                    }
                });
            }
        });
        h.add(make);
        h.dialog.show();
    }

    private void showTabTint(int idx) {
        for (int i = 0; i < 3; i++) {
            boolean on = i == idx;
            int col = on ? Fmt.PRIMARY : Fmt.MUTED;
            tabButtons[i].setTextColor(col);
            tabIcons[i].setColorFilter(col);
            android.graphics.drawable.GradientDrawable pill = new android.graphics.drawable.GradientDrawable();
            pill.setShape(android.graphics.drawable.GradientDrawable.RECTANGLE);
            pill.setCornerRadius(Fmt.dp(this, 14));
            pill.setColor(on ? (0x1F000000 | (Fmt.PRIMARY & 0xFFFFFF)) : 0x00000000);
            tabPills[i].setBackground(pill);
        }
    }

    private LinearLayout header(String title, String sub) {
        LinearLayout h = new LinearLayout(this);
        h.setOrientation(LinearLayout.VERTICAL);
        h.setBackgroundColor(Fmt.BG);
        int p = Fmt.dp(this, 20);
        h.setPadding(p, Fmt.dp(this, 18), p, Fmt.dp(this, 16));
        TextView t = Fmt.text(this, title, 34, Fmt.TEXT, true);
        t.setGravity(LocaleHelper.isRtl(this) ? Gravity.RIGHT : Gravity.LEFT);
        h.addView(t);
        TextView s = Fmt.text(this, sub, 15, Fmt.MUTED, false);
        s.setGravity(LocaleHelper.isRtl(this) ? Gravity.RIGHT : Gravity.LEFT);
        s.setPadding(0, Fmt.dp(this, 6), 0, 0);
        s.setMaxLines(2);
        s.setEllipsize(android.text.TextUtils.TruncateAt.END);
        h.addView(s);
        return h;
    }

    /** Nav bar: the large title shrinks and hands over to a small one as the list scrolls. */
    private FrameLayout topBar(int titleRes) {
        if (playlistId != 0) return playlistBar();
        FrameLayout wrap = new FrameLayout(this);
        wrap.setBackgroundColor(Fmt.BG);
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        int p = Fmt.dp(this, 16);
        bar.setPadding(p, 0, p, 0);
        largeTitle = Fmt.text(this, s(titleRes), 26, Fmt.TEXT, true);
        largeTitle.setSingleLine(true);
        largeTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        bar.addView(largeTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        // The app's own mark, red, right next to the name as the image has it.
        TextView mark = Fmt.text(this, "\u266b", 15, 0xFFFFFFFF, true);
        mark.setGravity(Gravity.CENTER);
        mark.setBackground(Fmt.round(Fmt.ACCENT_RED, 9, this));
        LinearLayout.LayoutParams mkp = new LinearLayout.LayoutParams(Fmt.dp(this, 28), Fmt.dp(this, 28));
        mkp.setMarginEnd(Fmt.dp(this, 12));
        bar.addView(mark, mkp);

        android.widget.ImageButton searchBtn = new android.widget.ImageButton(this);
        searchBtn.setImageResource(R.drawable.ic_search);
        searchBtn.setColorFilter(Fmt.TEXT);
        searchBtn.setBackground(Fmt.round(Fmt.CARD, 12, this));
        searchBtn.setPadding(Fmt.dp(this, 12), Fmt.dp(this, 12), Fmt.dp(this, 12), Fmt.dp(this, 12));
        searchBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (search == null) return;
                boolean show = search.getVisibility() != View.VISIBLE;
                search.setVisibility(show ? View.VISIBLE : View.GONE);
                Prefs.setShowSearch(MainActivity.this, show);
                if (!show) { search.setText(""); }
                else search.requestFocus();
            }
        });
        LinearLayout.LayoutParams sbp = new LinearLayout.LayoutParams(Fmt.dp(this, 44), Fmt.dp(this, 44));
        sbp.setMarginEnd(Fmt.dp(this, 8));
        bar.addView(searchBtn, sbp);
        android.widget.ImageButton moreBtn = new android.widget.ImageButton(this);
        moreBtn.setImageResource(R.drawable.ic_more);
        moreBtn.setColorFilter(Fmt.TEXT);
        moreBtn.setBackground(Fmt.round(Fmt.CARD, 12, this));
        moreBtn.setPadding(Fmt.dp(this, 12), Fmt.dp(this, 12), Fmt.dp(this, 12), Fmt.dp(this, 12));
        moreBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showLibraryMenu(); }
        });
        bar.addView(moreBtn, new LinearLayout.LayoutParams(Fmt.dp(this, 44), Fmt.dp(this, 44)));
        wrap.addView(bar, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Fmt.dp(this, 52)));
        navTitle = Fmt.text(this, s(R.string.app_name), 17, Fmt.TEXT, true);
        navTitle.setAlpha(0f);
        navTitle.setGravity(Gravity.CENTER);
        navTitle.setSingleLine(true);
        navTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        FrameLayout.LayoutParams np = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL);
        np.leftMargin = Fmt.dp(this, 96);
        np.rightMargin = Fmt.dp(this, 96);
        wrap.addView(navTitle, np);
        return wrap;
    }

    /** 0 keeps the large title; 1 shows only the small one. */
    private void setCollapse(float p) {
        if (largeTitle == null || navTitle == null) return;
        float v = Math.max(0f, Math.min(1f, p));
        largeTitle.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 34f - 12f * v);
        largeTitle.setAlpha(1f - Math.max(0f, (v - 0.55f) / 0.45f));
        navTitle.setAlpha(Math.max(0f, (v - 0.45f) / 0.55f));
    }

    /** Fixed small title for the scrolling tabs: it fades in as the big header leaves. */
    private FrameLayout compactBar(String title) {
        FrameLayout bar = new FrameLayout(this);
        bar.setBackgroundColor(Fmt.BG);
        ((android.graphics.drawable.ColorDrawable) bar.getBackground()).setAlpha(0);
        navTitle = Fmt.text(this, title, 17, Fmt.TEXT, true);
        navTitle.setAlpha(0f);
        navTitle.setGravity(Gravity.CENTER);
        navTitle.setSingleLine(true);
        navTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        FrameLayout.LayoutParams np = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL);
        np.leftMargin = Fmt.dp(this, 24);
        np.rightMargin = Fmt.dp(this, 24);
        bar.addView(navTitle, np);
        largeTitle = null;
        return bar;
    }

    /** The small bar floats over the page and only becomes solid once the big header is gone. */
    private void attachCollapse(ScrollView sc, final FrameLayout bar) {
        sc.setOnScrollChangeListener(new View.OnScrollChangeListener() {
            public void onScrollChange(View v, int x, int y, int oldX, int oldY) {
                if (navTitle == null) return;
                float p = Math.max(0f, Math.min(1f, y / (float) Fmt.dp(MainActivity.this, 36)));
                navTitle.setAlpha(Math.max(0f, (p - 0.4f) / 0.6f));
                android.graphics.drawable.Drawable bg = bar.getBackground();
                if (bg != null) bg.setAlpha((int) (255 * p));
            }
        });
    }

    private android.widget.ImageView chevron() {
        android.widget.ImageView iv = new android.widget.ImageView(this);
        iv.setImageResource(LocaleHelper.isRtl(this) ? R.drawable.ic_chevron_left : R.drawable.ic_chevron_right);
        iv.setColorFilter(Fmt.MUTED);
        return iv;
    }

    private boolean grouping() {
        boolean grouped = "album".equals(browseMode) || "artist".equals(browseMode) || "folder".equals(browseMode);
        return grouped && openGroup == null;
    }

    static final class Group {
        String key, title, sub, artist = "";
        AudioRepo.Item cover;
        int count;
        final List<String> albums = new ArrayList<String>();
    }

    private String groupKey(AudioRepo.Item it) {
        if ("album".equals(browseMode) || "artist".equals(browseMode)) {
            String v = "album".equals(browseMode) ? it.album : it.artist;
            v = v == null ? "" : v.trim();
            return v.length() == 0 ? "\u0000" : v;
        }
        int i = it.path.lastIndexOf('/');
        return i <= 0 ? "/" : it.path.substring(0, i);
    }

    private String groupTitle(String key, AudioRepo.Item it) {
        if ("\u0000".equals(key)) {
            return s("album".equals(browseMode) ? R.string.unknown_album : R.string.unknown_artist);
        }
        if ("album".equals(browseMode) || "artist".equals(browseMode)) return key;
        String t = key.substring(key.lastIndexOf('/') + 1);
        return t.length() == 0 ? key : t;
    }

    private String trackCount(int n) {
        return getResources().getQuantityString(R.plurals.group_tracks, n, n);
    }

    private String albumCount(int n) {
        return getResources().getQuantityString(R.plurals.group_albums, n, n);
    }

    private void buildGroups() {
        groups.clear();
        java.util.LinkedHashMap<String, Group> map = new java.util.LinkedHashMap<String, Group>();
        for (AudioRepo.Item it : shown) {
            String k = groupKey(it);
            Group g = map.get(k);
            if (g == null) {
                g = new Group();
                g.key = k;
                g.title = groupTitle(k, it);
                g.artist = it.artist == null ? "" : it.artist.trim();
                map.put(k, g);
            }
            g.count++;
            if ("artist".equals(browseMode)) {
                String al = it.album == null ? "" : it.album.trim();
                if (al.length() > 0 && !g.albums.contains(al)) g.albums.add(al);
            }
            if (g.cover == null || (!g.cover.hasCover && it.hasCover)) g.cover = it;
        }
        groups.addAll(map.values());
        java.util.Collections.sort(groups, new java.util.Comparator<Group>() {
            private final java.text.Collator col = com.aly.audiotagger.core.ArabicText.collator();
            public int compare(Group a, Group b) { return com.aly.audiotagger.core.ArabicText.compare(col, a.title, b.title); }
        });
        for (Group g : groups) {
            if ("artist".equals(browseMode)) {
                g.sub = albumCount(g.albums.size()) + " \u2022 " + trackCount(g.count);
            } else if ("album".equals(browseMode)) {
                String who = g.artist.length() == 0 ? s(R.string.unknown_artist) : g.artist;
                g.sub = who + " \u2022 " + trackCount(g.count);
            } else {
                g.sub = trackCount(g.count);
            }
        }
    }

    // ------------------------------------------------------------ songs tab

    private View buildListTab() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Fmt.BG);
        root.addView(topBar(listTitleRes()));

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        int p = Fmt.dp(this, 18);
        body.setPadding(p, Fmt.dp(this, 12), p, 0);
        root.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        permCard = new LinearLayout(this);
        permCard.setOrientation(LinearLayout.VERTICAL);
        permCard.setBackground(Fmt.round(Fmt.CARD, 12, this));
        permCard.setPadding(Fmt.dp(this, 16), Fmt.dp(this, 16), Fmt.dp(this, 16), Fmt.dp(this, 16));
        permTitle = Fmt.text(this, "", 17, Fmt.TEXT, true);
        permCard.addView(permTitle);
        permBody = Fmt.text(this, "", 13, Fmt.MUTED, false);
        permBody.setPadding(0, Fmt.dp(this, 6), 0, Fmt.dp(this, 12));
        permCard.addView(permBody);
        permButton = new Button(this);
        permButton.setAllCaps(false);
        permButton.setTextSize(15);
        permButton.setTextColor(0xFFFFFFFF);
        permButton.setBackground(Fmt.round(Fmt.PRIMARY, 12, this));
        permButton.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { requestIfNeeded(); }
        });
        permCard.addView(permButton);
        permCard.setVisibility(View.GONE);
        body.addView(permCard);

        {
            search = new EditText(this);
            Fonts.apply(search, "", 0);
            search.setHint(s(R.string.search_hint));
            search.setTextSize(15);
            search.setSingleLine(true);
            search.setTextColor(Fmt.TEXT);
            search.setHintTextColor(Fmt.MUTED);
            search.setBackground(Fmt.roundStroke(Fmt.CARD, 12, Fmt.LINE, 1, this));
            search.setPadding(Fmt.dp(this, 14), Fmt.dp(this, 10), Fmt.dp(this, 14), Fmt.dp(this, 10));
            search.addTextChangedListener(new TextWatcher() {
                public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
                public void onTextChanged(CharSequence s, int a, int b, int c) { filter(s.toString()); }
                public void afterTextChanged(Editable s) {}
            });
            body.addView(search);
            search.setVisibility(Prefs.showSearch(this) ? View.VISIBLE : View.GONE);
        }

        selectionBar = new LinearLayout(this);
        selectionBar.setOrientation(LinearLayout.HORIZONTAL);
        selectionBar.setGravity(Gravity.CENTER_VERTICAL);
        selectionBar.setBackgroundColor(Fmt.CARD);
        selectionBar.setPadding(Fmt.dp(this, 14), Fmt.dp(this, 10), Fmt.dp(this, 14), Fmt.dp(this, 10));
        selCount = Fmt.text(this, "", 13, Fmt.TEXT, true);
        selectionBar.addView(selCount, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView batchBtn = Fmt.text(this, s(R.string.batch_edit), 13, 0xFFFFFFFF, true);
        batchBtn.setPadding(Fmt.dp(this, 14), Fmt.dp(this, 8), Fmt.dp(this, 14), Fmt.dp(this, 8));
        batchBtn.setBackground(Fmt.round(Fmt.PRIMARY, 10, this));
        batchBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                // One song is not a batch: it opens its own editor, already filled with its tags.
                if (selected.size() == 1) {
                    String only = selected.iterator().next();
                    clearSelection();
                    stopPlayer();
                    Intent i = new Intent(MainActivity.this, EditorActivity.class);
                    i.putExtra("path", only);
                    startActivity(i);
                    return;
                }
                showBatch();
            }
        });
        LinearLayout.LayoutParams bbp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bbp.setMarginEnd(Fmt.dp(this, 8));
        selectionBar.addView(batchBtn, bbp);
        TextView addTo = Fmt.text(this, s(R.string.add_to_playlist), 13, Fmt.MUTED, false);
        addTo.setPadding(Fmt.dp(this, 10), Fmt.dp(this, 8), Fmt.dp(this, 10), Fmt.dp(this, 8));
        addTo.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showAddToPlaylist(); }
        });
        selectionBar.addView(addTo);
        TextView excl = Fmt.text(this, s(R.string.exclude), 13, Fmt.MUTED, false);
        excl.setPadding(Fmt.dp(this, 10), Fmt.dp(this, 8), Fmt.dp(this, 10), Fmt.dp(this, 8));
        excl.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { excludeSelected(); }
        });
        selectionBar.addView(excl);
        TextView cancel = Fmt.text(this, s(R.string.cancel), 13, Fmt.MUTED, false);
        cancel.setPadding(Fmt.dp(this, 10), Fmt.dp(this, 8), Fmt.dp(this, 4), Fmt.dp(this, 8));
        cancel.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { clearSelection(); }
        });
        selectionBar.addView(cancel);
        selectionBar.setVisibility(View.GONE);
        root.addView(selectionBar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        android.widget.HorizontalScrollView chipScroll = new android.widget.HorizontalScrollView(this);
        chipScroll.setHorizontalScrollBarEnabled(false);
        chipScroll.setClipToPadding(false);
        LinearLayout chipRow = new LinearLayout(this);
        chipRow.setOrientation(LinearLayout.HORIZONTAL);
        chipRow.setBackground(null);
        chipRow.setPadding(0, 0, 0, 0);
        // The five views of the library, exactly as the design has them.
        String[] chipModes = {"songs", "folder", "playlists", "favourites", "top", "album", "artist"};
        int[] chipLabels = {R.string.tab_songs, R.string.tab_folders, R.string.tab_playlists,
                R.string.tab_favourites, R.string.tab_top, R.string.tab_album, R.string.tab_artist};
        for (int i = 0; i < chipModes.length; i++) {
            final String mode = chipModes[i];
            TextView chip = Fmt.text(this, s(chipLabels[i]), 13, Fmt.MUTED, false);
            chip.setPadding(Fmt.dp(this, 14), Fmt.dp(this, 9), Fmt.dp(this, 14), Fmt.dp(this, 9));
            chip.setGravity(Gravity.CENTER);
            chip.setSingleLine(true);
            chip.setEllipsize(android.text.TextUtils.TruncateAt.END);
            chip.setTag(mode);
            chip.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { pickChip(mode); }
            });
            chips.put(mode, chip);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.setMarginStart(i == 0 ? 0 : Fmt.dp(this, 6));
            chipRow.addView(chip, clp);
        }
        chipScroll.addView(chipRow, new android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams csp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        csp.topMargin = Fmt.dp(this, 10);
        body.addView(chipScroll, csp);

        LinearLayout countRow = new LinearLayout(this);
        countRow.setOrientation(LinearLayout.HORIZONTAL);
        countRow.setGravity(Gravity.CENTER_VERTICAL);
        groupBack = Fmt.text(this, s(R.string.back), 13, Fmt.PRIMARY, true);
        android.graphics.drawable.Drawable gbd = getResources().getDrawable(
                LocaleHelper.isRtl(this) ? R.drawable.ic_chevron_right : R.drawable.ic_chevron_left).mutate();
        gbd.setColorFilter(Fmt.PRIMARY, android.graphics.PorterDuff.Mode.SRC_IN);
        int gbs = Fmt.dp(this, 16);
        gbd.setBounds(0, 0, gbs, gbs);
        groupBack.setCompoundDrawablesRelative(gbd, null, null, null);
        groupBack.setCompoundDrawablePadding(Fmt.dp(this, 2));
        groupBack.setPadding(0, Fmt.dp(this, 6), Fmt.dp(this, 12), Fmt.dp(this, 6));
        groupBack.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { goBack(); }
        });
        groupBack.setVisibility(View.GONE);
        countRow.addView(groupBack);
        count = Fmt.text(this, "", 13, Fmt.MUTED, false);
        count.setSingleLine(true);
        count.setEllipsize(android.text.TextUtils.TruncateAt.END);
        count.setPadding(Fmt.dp(this, 8), 0, 0, 0);
        countRow.addView(count, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        sortLabel = Fmt.text(this, "", 13, Fmt.MUTED, false);
        sortLabel.setPadding(Fmt.dp(this, 8), Fmt.dp(this, 6), 0, Fmt.dp(this, 6));
        sortLabel.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { pickSort(); }
        });
        Fmt.pressable(sortLabel);
        countRow.addView(sortLabel);
        selBtn = Fmt.text(this, s(R.string.select_all), 13, Fmt.PRIMARY, true);
        selBtn.setVisibility(View.GONE);
        selBtn.setPadding(Fmt.dp(this, 10), Fmt.dp(this, 6), Fmt.dp(this, 4), Fmt.dp(this, 6));
        selBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                java.util.List<String> visible = visiblePaths();
                if (!visible.isEmpty() && selected.containsAll(visible)) selected.removeAll(visible);
                else selected.addAll(visible);
                refreshSelection();
            }
        });
        countRow.addView(selBtn);
        LinearLayout.LayoutParams crp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        crp.topMargin = Fmt.dp(this, 8);
        body.addView(countRow, crp);

        // Folders the phone never indexed are only reachable through its own browser, so the
        // folders view offers it before the indexed ones.
        deviceFolders = Fmt.text(this, s(R.string.browse_device_folders), 13, Fmt.PRIMARY, true);
        deviceFolders.setPadding(Fmt.dp(this, 4), Fmt.dp(this, 10), Fmt.dp(this, 4), Fmt.dp(this, 10));
        deviceFolders.setMinimumHeight(Fmt.dp(this, 44));
        deviceFolders.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { FolderDialog.showForPlay(MainActivity.this); }
        });
        Fmt.pressable(deviceFolders);
        body.addView(deviceFolders);

        emptyBox = new LinearLayout(this);
        emptyBox.setOrientation(LinearLayout.VERTICAL);
        emptyBox.setGravity(Gravity.CENTER);
        emptyBox.setPadding(0, Fmt.dp(this, 48), 0, 0);
        android.widget.ImageView emptyIcon = new android.widget.ImageView(this);
        emptyIcon.setImageResource(R.drawable.ic_note);
        emptyIcon.setColorFilter(Fmt.MUTED);
        LinearLayout.LayoutParams eip = new LinearLayout.LayoutParams(Fmt.dp(this, 56), Fmt.dp(this, 56));
        emptyIcon.setPadding(Fmt.dp(this, 16), Fmt.dp(this, 16), Fmt.dp(this, 16), Fmt.dp(this, 16));
        emptyBox.addView(emptyIcon, eip);
        TextView emptyText = Fmt.text(this, s(emptyTextRes()), 15, Fmt.TEXT, true);
        emptyText.setGravity(Gravity.CENTER);
        emptyText.setPadding(0, Fmt.dp(this, 12), 0, Fmt.dp(this, 14));
        emptyBox.addView(emptyText);
        emptySoundsHint = Fmt.text(this, s(R.string.empty_sounds_hint), 13, Fmt.MUTED, false);
        emptySoundsHint.setGravity(Gravity.CENTER);
        emptySoundsHint.setPadding(Fmt.dp(this, 24), 0, Fmt.dp(this, 24), Fmt.dp(this, 12));
        emptySoundsHint.setVisibility(View.GONE);
        emptyBox.addView(emptySoundsHint);
        TextView emptyBtn = Fmt.text(this, s(R.string.open_folder), 13, 0xFFFFFFFF, true);
        emptyBtn.setGravity(Gravity.CENTER);
        emptyBtn.setPadding(Fmt.dp(this, 20), Fmt.dp(this, 10), Fmt.dp(this, 20), Fmt.dp(this, 10));
        emptyBtn.setBackground(Fmt.round(Fmt.PRIMARY, 12, this));
        emptyBtn.setText(s(R.string.open_folder));
        emptyBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { FolderDialog.show(MainActivity.this); }
        });
        emptyBtn.setMinWidth(Fmt.dp(this, 160));
        emptyBox.addView(emptyBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        emptyBox.setVisibility(View.GONE);
        body.addView(emptyBox);

        list = new ListView(this);
        list.setDivider(null);
        list.setDividerHeight(0);
        list.setBackground(null);
        list.setCacheColorHint(0x00000000);
        list.setVerticalScrollBarEnabled(false);
        list.setSelector(new android.graphics.drawable.ColorDrawable(0));
        adapter = new Adapter();
        list.setAdapter(adapter);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> parent, View view, int pos, long id) {
                if (grouping()) {
                    if (selecting) { toggleGroup(groups.get(pos).key); return; }
                    openGroup = groups.get(pos).key;
                    filter(search == null ? "" : search.getText().toString());
                    list.setSelection(0);
                    return;
                }
                AudioRepo.Item it = shown.get(pos);
                if (Nav.tapSelects(selecting, !selected.isEmpty())) { toggle(it.path); return; }
                // Tapping the row plays the song and opens the player.
                playItem(pos);
            }
        });
        list.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            public boolean onItemLongClick(AdapterView<?> parent, View view, int pos, long id) {
                if (grouping()) return true;
                if (playlistId != 0 && !selecting) { showPlaylistRowSheet(shown.get(pos)); return true; }
                selecting = true;
                toggle(shown.get(pos).path);
                return true;
            }
        });
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        llp.topMargin = Fmt.dp(this, 4);
        body.addView(list, llp);
        list.setOnScrollListener(new android.widget.AbsListView.OnScrollListener() {
            public void onScrollStateChanged(android.widget.AbsListView v, int state) {}
            public void onScroll(android.widget.AbsListView v, int first, int visible, int total) {
                int y = v.getFirstVisiblePosition() > 0
                        ? Fmt.dp(MainActivity.this, 40)
                        : (v.getChildCount() > 0 ? -v.getChildAt(0).getTop() : 0);
                setCollapse(y / (float) Fmt.dp(MainActivity.this, 40));
            }
        });
        refreshChips();
        refreshSelection();
        return root;
    }

    /** The views of one song row, kept on the row so scrolling rebinds instead of rebuilding. */
    private static final class Row {
        LinearLayout outer, box;
        ImageView thumb;
        TextView title, sub, tick, chip, dur;
        FrameLayout edit;
        View divider;
        AudioRepo.Item item;
        int pad, side;
    }

    private class Adapter extends BaseAdapter {
        public int getCount() { return grouping() ? groups.size() : shown.size(); }
        public Object getItem(int i) { return grouping() ? groups.get(i) : shown.get(i); }
        public long getItemId(int i) { return grouping() ? i : shown.get(i).id; }

        /**
         * The card shape for a position: rounded at the top, the bottom, both, or all of it.
         * A fresh instance per row, because two rows sharing one drawable would fight over
         * its bounds.
         */
        private android.graphics.drawable.GradientDrawable shape(int pos, int count) {
            android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
            g.setColor(Fmt.CARD);
            float r = Fmt.dp(MainActivity.this, 12);
            if (count <= 1) g.setCornerRadius(r);
            else if (pos == 0) g.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
            else if (pos == count - 1) g.setCornerRadii(new float[]{0, 0, 0, 0, r, r, r, r});
            return g;
        }

        public View getView(int pos, View reuse, ViewGroup parent) {
            if (grouping()) return groupRow(groups.get(pos));
            Row h;
            if (reuse != null && reuse.getTag() instanceof Row) {
                h = (Row) reuse.getTag();
            } else {
                h = buildRow();
                h.outer.setTag(h);
            }
            bindRow(h, shown.get(pos), pos);
            return h.outer;
        }

        private Row buildRow() {
            final Row h = new Row();
            h.pad = Fmt.dp(MainActivity.this, 14);
            h.side = Fmt.dp(MainActivity.this, 46);

            h.outer = new LinearLayout(MainActivity.this);
            h.outer.setOrientation(LinearLayout.VERTICAL);

            h.box = new LinearLayout(MainActivity.this);
            h.box.setOrientation(LinearLayout.HORIZONTAL);
            h.box.setGravity(Gravity.CENTER_VERTICAL);
            h.box.setPadding(h.pad, Fmt.dp(MainActivity.this, 10), h.pad, Fmt.dp(MainActivity.this, 10));

            h.thumb = new ImageView(MainActivity.this);
            h.thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
            LinearLayout.LayoutParams thp = new LinearLayout.LayoutParams(h.side, h.side);
            thp.setMarginEnd(Fmt.dp(MainActivity.this, 12));
            h.box.addView(h.thumb, thp);

            LinearLayout col = new LinearLayout(MainActivity.this);
            col.setOrientation(LinearLayout.VERTICAL);
            int startG = LocaleHelper.isRtl(MainActivity.this) ? Gravity.RIGHT : Gravity.LEFT;
            h.title = Fmt.text(MainActivity.this, "", 15, Fmt.TEXT, true);
            h.title.setMaxLines(1);
            h.title.setGravity(startG);
            h.title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            col.addView(h.title);
            h.sub = Fmt.text(MainActivity.this, "", 13, Fmt.MUTED, false);
            h.sub.setMaxLines(1);
            h.sub.setGravity(startG);
            h.sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
            h.sub.setPadding(0, Fmt.dp(MainActivity.this, 2), 0, 0);
            col.addView(h.sub);
            h.box.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            h.tick = Fmt.text(MainActivity.this, "\u2713", 13, 0xFFFFFFFF, true);
            h.tick.setGravity(Gravity.CENTER);
            h.tick.setBackground(Fmt.round(Fmt.PRIMARY, 9, MainActivity.this));
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(Fmt.dp(MainActivity.this, 20), Fmt.dp(MainActivity.this, 20));
            tp.setMarginEnd(Fmt.dp(MainActivity.this, 8));
            h.box.addView(h.tick, tp);

            // A lossless file gets the badge the image has; anything else gets nothing, because
            // a badge on every row stops being information.
            h.chip = Fmt.text(MainActivity.this, "", 10, 0xFF34C759, true);
            android.graphics.drawable.GradientDrawable badgeBg = new android.graphics.drawable.GradientDrawable();
            badgeBg.setColor(0x00000000);
            badgeBg.setCornerRadius(Fmt.dp(MainActivity.this, 6));
            badgeBg.setStroke(1, 0xFF34C759);
            h.chip.setBackground(badgeBg);
            h.chip.setPadding(Fmt.dp(MainActivity.this, 6), Fmt.dp(MainActivity.this, 2),
                    Fmt.dp(MainActivity.this, 6), Fmt.dp(MainActivity.this, 2));
            h.box.addView(h.chip);

            h.dur = Fmt.text(MainActivity.this, "", 12, Fmt.MUTED, false);
            h.dur.setPadding(Fmt.dp(MainActivity.this, 8), 0, Fmt.dp(MainActivity.this, 8), 0);
            h.box.addView(h.dur);

            // The row body plays, so the way into the editor is its own visible button rather
            // than the small chevron that used to sit at the end of the row.
            h.edit = new FrameLayout(MainActivity.this);
            h.edit.setBackground(Fmt.round(Fmt.SOFT, 9, MainActivity.this));
            h.edit.setContentDescription(s(R.string.editor_title));
            ImageView dots = new ImageView(MainActivity.this);
            dots.setImageResource(R.drawable.ic_more);
            dots.setColorFilter(Fmt.MUTED);
            h.edit.addView(dots, new FrameLayout.LayoutParams(Fmt.dp(MainActivity.this, 16), Fmt.dp(MainActivity.this, 16), Gravity.CENTER));
            h.edit.setContentDescription(s(R.string.row_edit));
            h.edit.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { showRowMenu(h.item); }
            });
            LinearLayout.LayoutParams ebp = new LinearLayout.LayoutParams(Fmt.dp(MainActivity.this, 36), Fmt.dp(MainActivity.this, 36));
            ebp.setMarginStart(Fmt.dp(MainActivity.this, 8));
            h.box.addView(h.edit, ebp);
            Fmt.pressable(h.edit);

            h.outer.addView(h.box, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            h.divider = new View(MainActivity.this);
            h.divider.setBackgroundColor(Fmt.LINE);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1);
            lp.setMarginStart(h.pad + h.side + Fmt.dp(MainActivity.this, 12));
            h.outer.addView(h.divider, lp);
            return h;
        }

        private void bindRow(Row h, AudioRepo.Item it, int pos) {
            h.item = it;
            h.outer.setBackgroundDrawable(shape(pos, shown.size()));

            boolean playing = it.path.equals(PlayerState.path);
            h.title.setText(it.title);
            h.title.setTextColor(playing ? Fmt.PRIMARY : Fmt.TEXT);
            String sub = it.artist.length() > 0 ? it.artist : s(R.string.unknown_artist);
            if (it.album.length() > 0) sub += " \u2022 " + it.album;
            h.sub.setText(sub);
            boolean lossless = "flac".equals(it.ext()) || "wav".equals(it.ext()) || "aiff".equals(it.ext());
            h.chip.setText(it.ext().toUpperCase(Locale.ROOT));
            h.chip.setVisibility(lossless ? View.VISIBLE : View.GONE);
            h.dur.setText(it.duration > 0 ? fmtDuration(it.duration) : "");

            boolean sel = Nav.tapSelects(selecting, !selected.isEmpty());
            h.tick.setVisibility(selected.contains(it.path) ? View.VISIBLE : View.GONE);
            // While a selection is running, the whole row selects; nothing in it opens the editor.
            h.edit.setVisibility(sel ? View.GONE : View.VISIBLE);

            h.thumb.setBackground(Fmt.round(Fmt.CHIP, Prefs.roundCovers(MainActivity.this) ? 23 : 8, MainActivity.this));
            h.thumb.setColorFilter(null);
            h.thumb.setPadding(0, 0, 0, 0);
            if (it.hasCover) {
                h.thumb.setImageDrawable(null);
                Thumbs.load(it, h.thumb, h.side);
            } else {
                h.thumb.setTag(null);
                h.thumb.setImageResource(R.drawable.ic_note);
                h.thumb.setColorFilter(Fmt.MUTED);
                int ip = Fmt.dp(MainActivity.this, 11);
                h.thumb.setPadding(ip, ip, ip, ip);
            }

            h.divider.setVisibility(pos < shown.size() - 1 ? View.VISIBLE : View.GONE);
        }
    }

    /** One album, artist or folder: cover, name and how many tracks sit inside. */
    private View groupRow(Group g) {
        int pos = groups.indexOf(g);
        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setBackgroundDrawable(Fmt.rowCard(this, pos, groups.size()));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int pad = Fmt.dp(this, 14);
        row.setPadding(pad, Fmt.dp(this, 10), pad, Fmt.dp(this, 10));
        int side = Fmt.dp(this, 52);
        android.widget.ImageView thumb = new android.widget.ImageView(this);
        thumb.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
        thumb.setBackground(Fmt.round(Fmt.CHIP, Prefs.roundCovers(this) ? 26 : 8, this));
        LinearLayout.LayoutParams thp = new LinearLayout.LayoutParams(side, side);
        thp.setMarginEnd(Fmt.dp(this, 12));
        row.addView(thumb, thp);
        if (g.cover != null && g.cover.hasCover) Thumbs.load(g.cover, thumb, side);
        else {
            thumb.setImageResource(R.drawable.ic_note);
            thumb.setColorFilter(Fmt.MUTED);
            thumb.setPadding(Fmt.dp(this, 13), Fmt.dp(this, 13), Fmt.dp(this, 13), Fmt.dp(this, 13));
        }
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        int startG = LocaleHelper.isRtl(this) ? Gravity.RIGHT : Gravity.LEFT;
        TextView t = Fmt.text(this, g.title, 15, Fmt.TEXT, true);
        t.setMaxLines(1);
        t.setGravity(startG);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        col.addView(t);
        TextView sub = Fmt.text(this, g.sub, 13, Fmt.MUTED, false);
        sub.setMaxLines(1);
        sub.setGravity(startG);
        sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
        sub.setPadding(0, Fmt.dp(this, 2), 0, 0);
        col.addView(sub);
        row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams cvp = new LinearLayout.LayoutParams(Fmt.dp(this, 18), Fmt.dp(this, 18));
        cvp.setMarginStart(Fmt.dp(this, 6));
        row.addView(chevron(), cvp);
        outer.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        if (pos < groups.size() - 1) {
            View line = new View(this);
            line.setBackgroundColor(Fmt.LINE);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1);
            lp.setMarginStart(pad + side + Fmt.dp(this, 12));
            outer.addView(line, lp);
        }
        return outer;
    }

    // ------------------------------------------------------------ playback

    /**
     * A tap on a song plays it and opens the player. The pencil on the row is the way into
     * the editor, so nothing about a row is a surprise.
     */
    private void playItem(int at) {
        java.util.List<String> paths = new ArrayList<String>();
        java.util.List<String> titles = new ArrayList<String>();
        java.util.List<String> artists = new ArrayList<String>();
        for (AudioRepo.Item it : shown) {
            paths.add(it.path);
            titles.add(it.title == null ? "" : it.title);
            artists.add(it.artist == null ? "" : it.artist);
        }
        if (paths.isEmpty()) return;
        PlaybackService.play(this, paths, titles, artists, Math.max(0, Math.min(at, paths.size() - 1)));
        openPlayer();
    }

    private void openPlayer() {
        try {
            startActivity(new Intent(this, PlayerActivity.class));
        } catch (Throwable ignored) {
        }
    }

    private void togglePlayPause() {
        PlaybackService.send(this, PlaybackService.CMD_TOGGLE, 0);
    }

    private void stopPlayer() {
        PlaybackService.send(this, PlaybackService.CMD_STOP, 0);
    }

    /** The editor has its own player, so the song in the background steps aside for it. */
    private void openEditor(AudioRepo.Item it) {
        if (it == null) return;
        PlaybackService.send(this, PlaybackService.CMD_PAUSE, 0);
        Intent i = new Intent(MainActivity.this, EditorActivity.class);
        i.putExtra("path", it.path);
        startActivity(i);
    }

    /** One place that draws the now-playing state: the bar, and the row of the current song. */
    private void refreshPlayUi() {
        if (miniBar == null) return;
        boolean has = PlayerState.hasTrack();
        miniBar.setVisibility(has ? View.VISIBLE : View.GONE);
        // The bar floats over the page, so the page has to end above it.
        content.setPadding(0, 0, 0, has ? barInset + Fmt.dp(this, 64) : barInset);
        if (has) {
            miniTitle.setText(PlayerState.title);
            miniArtist.setText(PlayerState.artist == null || PlayerState.artist.length() == 0
                    ? s(R.string.unknown_artist) : PlayerState.artist);
            miniToggle.setImageResource(PlayerState.playing ? R.drawable.ic_pause_solid : R.drawable.ic_play_solid);
            loadMiniCover(PlayerState.path, PlayerState.hasCover);
        }
        if (adapter != null) adapter.notifyDataSetChanged();
    }

    /** The bar's cover, read off the main thread; the cache makes a return instant. */
    private void loadMiniCover(final String path, final boolean hasCover) {
        final int side = Fmt.dp(this, 36);
        miniThumb.setTag(path);
        if (!hasCover) {
            miniThumb.setImageResource(R.drawable.ic_note);
            miniThumb.setColorFilter(Fmt.MUTED);
            int ip = Fmt.dp(this, 8);
            miniThumb.setPadding(ip, ip, ip, ip);
            return;
        }
        new Thread(new Runnable() {
            public void run() {
                final Bitmap bmp = Widgets.cover(MainActivity.this, path, side, 8);
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (!path.equals(miniThumb.getTag())) return;
                        miniThumb.setColorFilter(null);
                        miniThumb.setPadding(0, 0, 0, 0);
                        if (bmp != null) miniThumb.setImageBitmap(bmp);
                        else {
                            miniThumb.setImageResource(R.drawable.ic_note);
                            miniThumb.setColorFilter(Fmt.MUTED);
                            int ip = Fmt.dp(MainActivity.this, 8);
                            miniThumb.setPadding(ip, ip, ip, ip);
                        }
                    }
                });
            }
        }).start();
    }

    // ------------------------------------------------------------ selection

    private void toggle(String path) {
        if (selected.contains(path)) selected.remove(path);
        else selected.add(path);
        refreshSelection();
        refreshBatchCount();
    }

    private void clearSelection() {
        if (bResultCard != null) bResultCard.setVisibility(View.GONE);
        selecting = false;
        selected.clear();
        refreshSelection();
        refreshBatchCount();
    }

    private void refreshSelection() {
        if (selectionBar == null) return;
        // Nothing selected means selection mode is over: the bar goes, the header action hides,
        // and only a long press brings it back.
        if (selected.isEmpty()) selecting = false;
        selectionBar.setVisibility(selected.isEmpty() ? View.GONE : View.VISIBLE);
        if (!selected.isEmpty()) selCount.setText(getResources().getQuantityString(R.plurals.selected_count, selected.size(), selected.size()));
        if (selBtn != null) {
            boolean active = selecting || !selected.isEmpty();
            selBtn.setVisibility(active ? View.VISIBLE : View.GONE);
            java.util.List<String> visible = visiblePaths();
            boolean all = !visible.isEmpty() && selected.containsAll(visible);
            selBtn.setText(s(all ? R.string.deselect_all : R.string.select_all));
        }
        if (adapter != null) adapter.notifyDataSetChanged();
    }

    /** One of the five library views; playlists is its own screen, the rest filter this list. */
    private void pickChip(String mode) {
        if ("playlists".equals(mode)) {
            showTab(TAB_PLAYLISTS);
            return;
        }
        chipMode = mode;
        if ("folder".equals(mode)) browseMode = "folder";
        else if ("album".equals(mode)) browseMode = "album";
        else if ("artist".equals(mode)) browseMode = "artist";
        else browseMode = "songs";
        openGroup = null;
        folderMode = "folder".equals(mode);
        refreshChips();
        filter(search == null ? "" : search.getText().toString());
    }

    private void refreshChips() {
        for (java.util.Map.Entry<String, TextView> e : chips.entrySet()) {
            boolean on = e.getKey().equals(chipMode) && !"playlists".equals(e.getKey());
            TextView chip = e.getValue();
            chip.setTextColor(on ? 0xFFFFFFFF : Fmt.MUTED);
            chip.setBackground(Fmt.round(on ? Fmt.ACCENT_RED : Fmt.CARD, 16, this));
        }
        if (sortLabel != null) sortLabel.setText(getString(R.string.sort_prefix, sortName()));
        if (deviceFolders != null) {
            deviceFolders.setVisibility("folder".equals(chipMode) && openGroup == null
                    ? View.VISIBLE : View.GONE);
        }
    }

    private String sortName() {
        String o = Prefs.sortOrder(this);
        if ("artist".equals(o)) return s(R.string.sort_artist);
        if ("album".equals(o)) return s(R.string.sort_album);
        if ("modified".equals(o)) return s(R.string.sort_date);
        if ("duration".equals(o)) return s(R.string.sort_duration);
        return s(R.string.sort_title);
    }

    /** The overflow: sort, the old quick filters, rescan, settings and about. */
    private void showLibraryMenu() {
        final Sheet.Handle h = Sheet.open(this, s(R.string.tab_library));
        TextView sort = Fmt.text(this, s(R.string.sort_by), Fmt.T_SUB, Fmt.PRIMARY, true);
        sort.setPadding(0, Fmt.dp(this, 14), 0, Fmt.dp(this, 14));
        sort.setMinimumHeight(Fmt.dp(this, 48));
        sort.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { h.dismiss(); pickSort(); }
        });
        Fmt.pressable(sort);
        h.add(sort);
        TextView rescan = Fmt.text(this, s(R.string.rescan), Fmt.T_SUB, Fmt.PRIMARY, true);
        rescan.setPadding(0, Fmt.dp(this, 14), 0, Fmt.dp(this, 14));
        rescan.setMinimumHeight(Fmt.dp(this, 48));
        rescan.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                h.dismiss();
                AudioRepo.COVER_CACHE_CLEAR();
                reload();
                Toast.makeText(MainActivity.this, s(R.string.rescanned), Toast.LENGTH_SHORT).show();
            }
        });
        Fmt.pressable(rescan);
        h.add(rescan);
        TextView settings = Fmt.text(this, s(R.string.tab_settings), Fmt.T_SUB, Fmt.PRIMARY, true);
        settings.setPadding(0, Fmt.dp(this, 14), 0, Fmt.dp(this, 14));
        settings.setMinimumHeight(Fmt.dp(this, 48));
        settings.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { h.dismiss(); showTab(TAB_SETTINGS); }
        });
        Fmt.pressable(settings);
        h.add(settings);
        h.dialog.show();
    }

    private static String fmtDuration(long ms) {
        long total = Math.max(0, ms) / 1000L;
        return (total / 60L) + ":" + (total % 60L < 10 ? "0" : "") + (total % 60L);
    }

    /** The row's own menu: what he can do with this one song. */
    private void showRowMenu(final AudioRepo.Item it) {
        if (it == null) return;
        final Sheet.Handle h = Sheet.open(this, it.title);
        TextView play = rowAction(s(R.string.row_play));
        play.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                h.dismiss();
                int at = shown.indexOf(it);
                playItem(at < 0 ? 0 : at);
            }
        });
        h.add(play);
        TextView edit = rowAction(s(R.string.row_edit));
        edit.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { h.dismiss(); openEditor(it); }
        });
        h.add(edit);
        TextView add = rowAction(s(R.string.row_queue));
        add.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                h.dismiss();
                selected.clear();
                selected.add(it.path);
                showAddToPlaylist();
            }
        });
        h.add(add);
        final boolean fav = PlayerState.isFavourite(this, it.path);
        TextView heart = rowAction(s(fav ? R.string.row_unfavourite : R.string.row_favourite));
        heart.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                h.dismiss();
                PlayerState.toggleFavourite(MainActivity.this, it.path);
                filter(search == null ? "" : search.getText().toString());
            }
        });
        h.add(heart);
        h.dialog.show();
    }

    private TextView rowAction(String label) {
        TextView t = Fmt.text(this, label, Fmt.T_SUB, Fmt.PRIMARY, true);
        t.setPadding(0, Fmt.dp(this, 14), 0, Fmt.dp(this, 14));
        t.setMinimumHeight(Fmt.dp(this, 48));
        Fmt.pressable(t);
        return t;
    }

    /** The songs a select-all would touch: exactly what is on screen right now. */
    private java.util.List<String> visiblePaths() {
        java.util.List<String> out = new ArrayList<String>();
        for (AudioRepo.Item it : shown) out.add(it.path);
        return out;
    }

    private void excludeSelected() {
        if (selected.isEmpty()) return;
        Set<String> ex = Prefs.excludedFiles(this);
        ex.addAll(selected);
        Prefs.setExcludedFiles(this, ex);
        int n = selected.size();
        clearSelection();
        reload();
        Toast.makeText(this, getString(R.string.excluded_toast, n), Toast.LENGTH_LONG).show();
    }

    // ------------------------------------------------------------ batch tab

    private View buildBatchTab() {
        String title = s(R.string.tab_batch);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Fmt.BG);
        ScrollView sc = new ScrollView(this);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.addView(header(s(R.string.tab_batch), s(R.string.batch_sub)));
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        int p = Fmt.dp(this, 18);
        body.setPadding(p, Fmt.dp(this, 12), p, Fmt.dp(this, 28));

        bCount = Fmt.text(this, "", 13, Fmt.PRIMARY, true);
        bCount.setPadding(0, 0, 0, Fmt.dp(this, 8));
        body.addView(bCount);

        LinearLayout coverCard = new LinearLayout(this);
        coverCard.setOrientation(LinearLayout.VERTICAL);
        coverCard.setGravity(Gravity.CENTER_HORIZONTAL);
        coverCard.setBackground(Fmt.round(Fmt.CARD, 12, this));
        coverCard.setPadding(Fmt.dp(this, 16), Fmt.dp(this, 16), Fmt.dp(this, 16), Fmt.dp(this, 16));
        bCover = new ImageView(this);
        bCover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        bCover.setBackground(Fmt.round(Fmt.SOFT, 12, this));
        bCover.setImageResource(R.drawable.ic_note);
        bCover.setColorFilter(Fmt.MUTED);
        bCover.setPadding(Fmt.dp(this, 43), Fmt.dp(this, 43), Fmt.dp(this, 43), Fmt.dp(this, 43));
        coverCard.addView(bCover, new LinearLayout.LayoutParams(Fmt.dp(this, 110), Fmt.dp(this, 110)));
        bCoverHint = Fmt.text(this, s(R.string.cover_keep), 13, Fmt.MUTED, false);
        bCoverHint.setGravity(Gravity.CENTER);
        bCoverHint.setPadding(0, Fmt.dp(this, 8), 0, 0);
        coverCard.addView(bCoverHint);

        coverStatus = Fmt.text(this, s(R.string.fetch_covers_hint), 13, Fmt.MUTED, false);
        coverStatus.setGravity(Gravity.CENTER);
        coverStatus.setPadding(0, Fmt.dp(this, 8), 0, 0);
        coverCard.addView(coverStatus);
        final TextView coverBtn = Fmt.text(this, s(R.string.fetch_covers), 15, 0xFFFFFFFF, true);
        coverBtn.setGravity(Gravity.CENTER);
        coverBtn.setPadding(0, Fmt.dp(this, 12), 0, Fmt.dp(this, 12));
        coverBtn.setBackground(Fmt.round(Fmt.PRIMARY, 12, this));
        coverBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (coverRunning) { coverStop = true; return; }
                fetchBatchCovers(coverBtn);
            }
        });
        LinearLayout.LayoutParams cbp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cbp.topMargin = Fmt.dp(this, 10);
        coverCard.addView(coverBtn, cbp);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        TextView pick = smallButton(s(R.string.cover_all), true);
        pick.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { pickBatchCover(); }
        });
        TextView none = smallButton(s(R.string.cover_none), false);
        none.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                bCoverBytes = null;
                bRemoveCover = true;
                bCover.setImageResource(R.drawable.ic_note);
                bCover.setColorFilter(Fmt.MUTED);
                bCover.setBackground(Fmt.round(Fmt.SOFT, 12, MainActivity.this));
                bCoverHint.setText(s(R.string.cover_all_remove));
            }
        });
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Fmt.dp(this, 40));
        bp.setMarginStart(Fmt.dp(this, 6));
        bp.setMarginEnd(Fmt.dp(this, 6));
        row.setPadding(0, Fmt.dp(this, 12), 0, 0);
        row.addView(pick, bp);
        row.addView(none, bp);
        coverCard.addView(row);
        body.addView(coverCard);

        LinearLayout fields = new LinearLayout(this);
        fields.setOrientation(LinearLayout.VERTICAL);
        fields.setBackground(Fmt.round(Fmt.CARD, 12, this));
        fields.setPadding(Fmt.dp(this, 16), Fmt.dp(this, 8), Fmt.dp(this, 16), Fmt.dp(this, 12));
        bTitle = addField(fields, s(R.string.field_title));
        bArtist = addField(fields, s(R.string.field_artist));
        bAlbum = addField(fields, s(R.string.field_album));
        bAlbumArtist = addField(fields, s(R.string.field_album_artist));
        LinearLayout bt = new LinearLayout(this);
        bt.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout btc = new LinearLayout(this);
        btc.setOrientation(LinearLayout.VERTICAL);
        LinearLayout bdc = new LinearLayout(this);
        bdc.setOrientation(LinearLayout.VERTICAL);
        bTrack = addField(btc, s(R.string.field_track));
        bDisc = addField(bdc, s(R.string.field_disc));
        LinearLayout.LayoutParams bh1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        bt.addView(btc, bh1);
        LinearLayout.LayoutParams bh2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        bh2.rightMargin = Fmt.dp(this, 10);
        bt.addView(bdc, bh2);
        fields.addView(bt);
        bGenre = addField(fields, s(R.string.field_genre));
        bYear = addField(fields, s(R.string.field_year));
        bComment = addField(fields, s(R.string.field_comment));
        LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fp.topMargin = Fmt.dp(this, 12);
        body.addView(fields, fp);

        bStatus = Fmt.text(this, "", 13, Fmt.MUTED, false);
        bStatus.setPadding(Fmt.dp(this, 4), Fmt.dp(this, 10), Fmt.dp(this, 4), 0);
        body.addView(bStatus);

        final Button apply = new Button(this);
        bApply = apply;
        apply.setAllCaps(false);
        apply.setTextSize(16);
        apply.setText(s(R.string.apply_selected));
        apply.setTextColor(0xFFFFFFFF);
        apply.setBackground(Fmt.round(Fmt.PRIMARY, 14, this));
        apply.setPadding(0, Fmt.dp(this, 12), 0, Fmt.dp(this, 12));
        apply.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (bRunning) { bCancel.set(true); apply.setEnabled(false); return; }
                runBatch();
            }
        });
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ap.topMargin = Fmt.dp(this, 12);
        body.addView(apply, ap);

        page.addView(body);
        sc.addView(page);
        FrameLayout frame = new FrameLayout(this);
        frame.addView(sc, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        FrameLayout bar = compactBar(title);
        frame.addView(bar, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Fmt.dp(this, 52), Gravity.TOP));
        attachCollapse(sc, bar);
        root.addView(frame, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        android.widget.ImageView backIc = new android.widget.ImageView(this);
        backIc.setImageResource(LocaleHelper.isRtl(this) ? R.drawable.ic_chevron_right : R.drawable.ic_chevron_left);
        backIc.setColorFilter(Fmt.PRIMARY);
        backIc.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { goBack(); }
        });
        backIc.setPadding(Fmt.dp(this, 12), Fmt.dp(this, 12), Fmt.dp(this, 12), Fmt.dp(this, 12));
        FrameLayout.LayoutParams bic = new FrameLayout.LayoutParams(Fmt.dp(this, 48), Fmt.dp(this, 48));
        bic.gravity = Gravity.START | Gravity.CENTER_VERTICAL;
        bic.setMarginStart(Fmt.dp(this, 6));
        bar.addView(backIc, bic);

        bResultCard = new LinearLayout(this);
        bResultCard.setOrientation(LinearLayout.VERTICAL);
        bResultCard.setBackgroundColor(Fmt.CARD);
        bResultCard.setPadding(Fmt.dp(this, 16), Fmt.dp(this, 12), Fmt.dp(this, 16), Fmt.dp(this, 12));
        bResultText = Fmt.text(this, "", 13, Fmt.TEXT, true);
        bResultCard.addView(bResultText);
        bResultDetail = Fmt.text(this, "", 13, Fmt.MUTED, false);
        bResultDetail.setPadding(0, Fmt.dp(this, 6), 0, 0);
        bResultDetail.setVisibility(View.GONE);
        bResultCard.addView(bResultDetail);
        final TextView detailsToggle = Fmt.text(this, s(R.string.batch_details), 13, Fmt.PRIMARY, true);
        detailsToggle.setPadding(0, Fmt.dp(this, 8), 0, 0);
        detailsToggle.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                boolean show = bResultDetail.getVisibility() != View.VISIBLE;
                bResultDetail.setVisibility(show ? View.VISIBLE : View.GONE);
                detailsToggle.setText(show ? s(R.string.batch_hide_details) : s(R.string.batch_details));
            }
        });
        bResultCard.addView(detailsToggle);
        TextView doneBtn = Fmt.text(this, s(R.string.batch_done_btn), 15, 0xFFFFFFFF, true);
        doneBtn.setGravity(Gravity.CENTER);
        doneBtn.setPadding(0, Fmt.dp(this, 12), 0, Fmt.dp(this, 12));
        doneBtn.setBackground(Fmt.round(Fmt.PRIMARY, 12, this));
        doneBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { goBack(); }
        });
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = Fmt.dp(this, 12);
        bResultCard.addView(doneBtn, dlp);
        bResultCard.setVisibility(View.GONE);
        root.addView(bResultCard, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        refreshBatchCount();
        return root;
    }

    /** Track and disc are digits only; null when they are fine. */
    private String checkBatchNumbers(String track, String disc) {
        if (track != null && track.trim().length() > 0 && !track.trim().matches("[0-9]+")) return s(R.string.invalid_track);
        if (disc != null && disc.trim().length() > 0 && !disc.trim().matches("[0-9]+")) return s(R.string.invalid_disc);
        return null;
    }

    private void refreshBatchCount() {
        if (bCount == null) return;
        if (selected.isEmpty()) {
            bCount.setText(s(R.string.batch_none));
            bCount.setTextColor(Fmt.MUTED);
        } else {
            bCount.setText(getResources().getQuantityString(R.plurals.batch_count, selected.size(), selected.size()));
            bCount.setTextColor(Fmt.PRIMARY);
        }
    }

    private void pickBatchCover() {
        try {
            Intent i = new Intent(Intent.ACTION_GET_CONTENT);
            i.setType("image/*");
            i.addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(i, 51);
        } catch (Throwable t) {
            Toast.makeText(this, s(R.string.no_image_picker), Toast.LENGTH_SHORT).show();
        }
    }

    private static final int REQ_WRITE_BATCH = 71;
    private static final int REQ_WRITE_COVERS = 72;

    private void runBatch() {
        if (selected.isEmpty()) {
            Toast.makeText(this, s(R.string.pick_files_first), Toast.LENGTH_SHORT).show();
            return;
        }
        // One system dialog for every file in the run; without it each write is refused.
        if (askWriteAll(itemsFor(new ArrayList<String>(selected)), REQ_WRITE_BATCH)) return;
        // What will change is shown before anything is written, not after.
        showBatchPreview();
    }

    /** Reads every file in the selection and says what the batch would change. */
    private void showBatchPreview() {
        final TagData t = batchTemplate();
        if (t == null) return;
        final Sheet.Handle h = Sheet.open(this, s(R.string.batch_preview_title));
        final TextView status = Fmt.text(this, s(R.string.batch_preview_reading), Fmt.T_SUB, Fmt.MUTED, false);
        h.body.addView(status);
        h.dialog.show();
        final List<String> paths = new ArrayList<String>(selected);
        new Thread(new Runnable() {
            public void run() {
                final BatchRunner.Preview p = BatchRunner.preview(MainActivity.this, paths, t);
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (isFinishing()) return;
                        h.body.removeAllViews();
                        TextView head = Fmt.text(MainActivity.this, p.summary(MainActivity.this), Fmt.T_SUB, Fmt.TEXT, true);
                        h.body.addView(head);
                        if (p.unreadable > 0) {
                            TextView bad = Fmt.text(MainActivity.this,
                                    getString(R.string.batch_preview_unreadable, p.unreadable), Fmt.T_FOOT, Fmt.ACCENT_RED, false);
                            bad.setPadding(0, Fmt.dp(MainActivity.this, 6), 0, 0);
                            h.body.addView(bad);
                        }
                        StringBuilder fields = new StringBuilder();
                        for (java.util.Map.Entry<String, Integer> e : p.fields.entrySet()) {
                            if (fields.length() > 0) fields.append("، ");
                            fields.append(e.getKey()).append(" (").append(e.getValue()).append(")");
                        }
                        if (fields.length() > 0) {
                            TextView f = Fmt.text(MainActivity.this, getString(R.string.batch_preview_fields, fields.toString()),
                                    Fmt.T_FOOT, Fmt.MUTED, false);
                            f.setPadding(0, Fmt.dp(MainActivity.this, 8), 0, 0);
                            h.body.addView(f);
                        }
                        for (String line : p.lines) {
                            TextView l = Fmt.text(MainActivity.this, line, Fmt.T_FOOT, Fmt.TEXT, false);
                            l.setPadding(0, Fmt.dp(MainActivity.this, 6), 0, 0);
                            l.setMaxLines(2);
                            l.setEllipsize(android.text.TextUtils.TruncateAt.END);
                            h.body.addView(l);
                        }
                        if (p.changing == 0) {
                            TextView none = Fmt.text(MainActivity.this, s(R.string.batch_preview_nothing),
                                    Fmt.T_FOOT, Fmt.MUTED, false);
                            none.setPadding(0, Fmt.dp(MainActivity.this, 10), 0, 0);
                            h.body.addView(none);
                        }
                        h.body.addView(Sheet.action(MainActivity.this,
                                getString(R.string.batch_preview_apply, p.changing), true, new View.OnClickListener() {
                                    public void onClick(View v) {
                                        h.dismiss();
                                        runBatchNow();
                                    }
                                }));
                        h.body.addView(Sheet.action(MainActivity.this, s(R.string.cancel), false,
                                new View.OnClickListener() {
                                    public void onClick(View v) { h.dismiss(); }
                                }));
                    }
                });
            }
        }).start();
    }

    /** The values the batch form holds, built once so the preview and the run agree. */
    private TagData batchTemplate() {
        String bad = checkBatchNumbers(bTrack.getText().toString(), bDisc.getText().toString());
        if (bad != null) {
            Toast.makeText(this, bad, Toast.LENGTH_SHORT).show();
            return null;
        }
        TagData t = new TagData();
        t.partial = true;
        t.title = bTitle.getText().toString();
        t.artist = bArtist.getText().toString();
        t.album = bAlbum.getText().toString();
        t.albumArtist = bAlbumArtist.getText().toString();
        t.track = bTrack.getText().toString();
        t.disc = bDisc.getText().toString();
        t.comment = bComment.getText().toString();
        t.genre = bGenre.getText().toString();
        t.year = bYear.getText().toString();
        t.cover = bCoverBytes;
        t.coverMime = bCoverMime;
        t.removeCover = bRemoveCover;
        if (t.artist.trim().isEmpty() && t.album.trim().isEmpty() && t.albumArtist.trim().isEmpty()
                && t.genre.trim().isEmpty() && t.year.trim().isEmpty() && t.cover == null && !t.removeCover) {
            Toast.makeText(this, s(R.string.fill_something), Toast.LENGTH_SHORT).show();
            return null;
        }
        return t;
    }

    private void runBatchNow() {
        String bad = checkBatchNumbers(bTrack.getText().toString(), bDisc.getText().toString());
        if (bad != null) {
            Toast.makeText(this, bad, Toast.LENGTH_SHORT).show();
            return;
        }
        final TagData t = new TagData();
        t.partial = true;
        t.title = bTitle.getText().toString();
        t.artist = bArtist.getText().toString();
        t.album = bAlbum.getText().toString();
        t.albumArtist = bAlbumArtist.getText().toString();
        t.track = bTrack.getText().toString();
        t.disc = bDisc.getText().toString();
        t.comment = bComment.getText().toString();
        t.genre = bGenre.getText().toString();
        t.year = bYear.getText().toString();
        t.cover = bCoverBytes;
        t.coverMime = bCoverMime;
        t.removeCover = bRemoveCover;
        if (t.artist.trim().isEmpty() && t.album.trim().isEmpty() && t.albumArtist.trim().isEmpty()
                && t.genre.trim().isEmpty() && t.year.trim().isEmpty() && t.cover == null && !t.removeCover) {
            Toast.makeText(this, s(R.string.fill_something), Toast.LENGTH_SHORT).show();
            return;
        }
        bStatus.setText(s(R.string.batch_working));
        bRunning = true;
        bCancel.set(false);
        bApply.setText(s(R.string.batch_stop));
        final List<String> paths = new ArrayList<String>(selected);
        new Thread(new Runnable() {
            public void run() {
                final BatchRunner.Summary s = BatchRunner.run(MainActivity.this, paths, t, new BatchRunner.Progress() {
                    public void onFile(final int done, final int total, final String name) {
                        runOnUiThread(new Runnable() {
                            public void run() { bStatus.setText(getString(R.string.working_file, done, total, name)); }
                        });
                    }
                }, bCancel);
                runOnUiThread(new Runnable() {
                    public void run() {
                        bRunning = false;
                        bApply.setEnabled(true);
                        bApply.setText(s(R.string.apply_selected));
                        bStatus.setText(s.stopped ? getString(R.string.batch_stopped, s.results.size(), s.results.size() + s.skipped) : getString(R.string.batch_done_status, s.ok, s.results.size()));
                        showBatchSummary(s);
                        clearSelection();
                        reload();
                    }
                });
            }
        }).start();
    }

    private void showBatchSummary(BatchRunner.Summary s) {
        if (bResultCard == null) return;
        bResultText.setText(getResources().getQuantityString(R.plurals.batch_result_head, s.ok, s.ok).replace("\n", " ").trim());
        StringBuilder detail = new StringBuilder();
        for (BatchRunner.ItemResult r : s.results) {
            if (r.ok && !r.changes.isEmpty()) detail.append("✓ ").append(r.name).append(" — ").append(getString(R.string.batch_fields_changed, r.changes.size())).append("\n");
        }
        for (BatchRunner.ItemResult r : s.results) {
            if (!r.ok) detail.append("✕ ").append(r.name).append(" — ").append(r.error).append("\n");
        }
        // A file whose tags did not read back after the write is named, not counted as done.
        for (BatchRunner.ItemResult r : s.results) {
            if (r.ok && !r.unverified.isEmpty()) {
                detail.append("! ").append(r.name).append(" — ")
                        .append(getString(R.string.batch_unverified, r.unverified.size())).append("\n");
            }
        }
        bResultDetail.setText(detail.toString().trim());
        bResultCard.setVisibility(View.VISIBLE);
        if (s.failed > 0) {
            String first = "";
            for (BatchRunner.ItemResult r : s.results) {
                if (!r.ok) { first = r.error == null ? "" : r.error; break; }
            }
            ErrorLog.add(this, s(R.string.screen_batch), getString(R.string.log_batch_failed, s.failed, first));
        }
        if (s.ok > 0) {
            EditText[] fields = {bTitle, bArtist, bAlbum, bAlbumArtist, bGenre, bYear, bTrack, bComment, bDisc};
            for (EditText f : fields) if (f != null) f.setText("");
        }
    }

    // ------------------------------------------------------------ settings tab

    /** Caption above a group of rows, the way iOS labels a settings card. */
    private TextView caption(String text) {
        TextView t = Fmt.text(this, text, 13, Fmt.MUTED, false);
        t.setPadding(Fmt.dp(this, 4), Fmt.dp(this, 12), Fmt.dp(this, 4), Fmt.dp(this, 6));
        return t;
    }

    private void divider(LinearLayout card) {
        View line = new View(this);
        line.setBackgroundColor(Fmt.LINE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1);
        lp.setMarginStart(Fmt.dp(this, 16));
        card.addView(line, lp);
    }

    /** One settings row: label on the leading edge, control on the trailing edge. */
    private LinearLayout row(String label, View trailing, int labelColor, boolean bold) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(Fmt.dp(this, 48));
        r.setPadding(Fmt.dp(this, 16), Fmt.dp(this, 8), Fmt.dp(this, 16), Fmt.dp(this, 8));
        TextView t = Fmt.text(this, label, 17, labelColor, bold);
        r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (trailing != null) r.addView(trailing);
        return r;
    }

    private LinearLayout chevronRow(String label, View.OnClickListener click) {
        LinearLayout r = row(label, chevron(), Fmt.TEXT, false);
        r.setClickable(true);
        r.setOnClickListener(click);
        Fmt.pressable(r);
        return r;
    }

    /** iOS segmented control: a soft track with a raised card pill on the chosen segment. */
    private LinearLayout segmented(String[] labels, int sel, final android.widget.AdapterView.OnItemClickListener pick) {
        LinearLayout track = new LinearLayout(this);
        track.setOrientation(LinearLayout.HORIZONTAL);
        track.setBackground(Fmt.round(Fmt.SOFT, 9, this));
        track.setPadding(Fmt.dp(this, 2), Fmt.dp(this, 2), Fmt.dp(this, 2), Fmt.dp(this, 2));
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            boolean on = i == sel;
            TextView b = Fmt.text(this, labels[i], 13, on ? Fmt.TEXT : Fmt.MUTED, on);
            b.setGravity(Gravity.CENTER);
            b.setPadding(0, Fmt.dp(this, 7), 0, Fmt.dp(this, 7));
            b.setMinimumHeight(Fmt.dp(this, 44));
            b.setSingleLine(true);
            b.setEllipsize(android.text.TextUtils.TruncateAt.END);
            if (on) {
                b.setBackground(Fmt.round(Fmt.CARD, 7, this));
                b.setElevation(Fmt.dp(this, 2));
            }
            b.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    pick.onItemClick(null, v, idx, idx);
                }
            });
            track.addView(b, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        return track;
    }

    /** iOS stepper: minus and plus in one small control with a hairline between them. */
    private LinearLayout stepper(final TextView value, final int step, final int min, final Runnable after) {
        LinearLayout st = new LinearLayout(this);
        st.setOrientation(LinearLayout.HORIZONTAL);
        st.setBackground(Fmt.roundStroke(Fmt.FIELD, 8, Fmt.LINE, 1, this));
        st.setClipToOutline(true);
        st.setOutlineProvider(android.view.ViewOutlineProvider.BACKGROUND);
        TextView minus = Fmt.text(this, "\u2212", 20, Fmt.TEXT, false);
        TextView plus = Fmt.text(this, "+", 20, Fmt.TEXT, false);
        TextView[] both = {minus, plus};
        for (TextView b : both) {
            b.setGravity(Gravity.CENTER);
            b.setLayoutParams(new LinearLayout.LayoutParams(Fmt.dp(this, 46), Fmt.dp(this, 48)));
        }
        View line = new View(this);
        line.setBackgroundColor(Fmt.LINE);
        minus.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Prefs.setMinSizeKb(MainActivity.this, Math.max(min, Prefs.minSizeKb(MainActivity.this) - step));
                value.setText(getString(R.string.min_size_value, Prefs.minSizeKb(MainActivity.this)));
                after.run();
            }
        });
        plus.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Prefs.setMinSizeKb(MainActivity.this, Math.min(20000, Prefs.minSizeKb(MainActivity.this) + step));
                value.setText(getString(R.string.min_size_value, Prefs.minSizeKb(MainActivity.this)));
                after.run();
            }
        });
        st.addView(minus);
        st.addView(line, new LinearLayout.LayoutParams(1, ViewGroup.LayoutParams.MATCH_PARENT));
        st.addView(plus);
        return st;
    }

    /** SimpleTag-style settings: flat rows on the page, a bold accent header per section. */
    private View buildSettingsTab() {
        String title = s(R.string.tab_settings);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Fmt.BG);

        ScrollView sc = new ScrollView(this);
        settingsScroll = sc;
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.addView(header(title, s(R.string.settings_sub)));
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, 0, 0, Fmt.dp(this, 28));

        // ---- appearance
        body.addView(sectionHeader(R.string.sec_appearance));
        final int mode = Prefs.themeMode(this);
        body.addView(flatRow(R.drawable.ic_theme, s(R.string.row_theme), themeName(mode), null, true,
                new View.OnClickListener() {
                    public void onClick(View v) {
                        choiceDialog(R.string.row_theme,
                                new String[]{s(R.string.theme_system), s(R.string.theme_light), s(R.string.theme_dark)}, mode,
                                new Choice() {
                                    public void pick(int i) {
                                        Prefs.setThemeMode(MainActivity.this, i);
                                        rebuildKeepingPlace();
                                    }
                                });
                    }
                }));

        // The dark style is a second axis: it only matters while the mode resolves to dark.
        final int style = Prefs.darkStyle(this);
        body.addView(flatRow(R.drawable.ic_circle, s(R.string.row_dark_style),
                style == 1 ? s(R.string.dark_style_pure) : s(R.string.dark_style_soft), null, true,
                new View.OnClickListener() {
                    public void onClick(View v) {
                        choiceDialog(R.string.row_dark_style,
                                new String[]{s(R.string.dark_style_soft), s(R.string.dark_style_pure)},
                                Prefs.darkStyle(MainActivity.this), new Choice() {
                                    public void pick(int i) {
                                        Prefs.setDarkStyle(MainActivity.this, i);
                                        rebuildKeepingPlace();
                                    }
                                });
                    }
                }));
        final int acc = Prefs.accent(this);
        body.addView(flatRow(R.drawable.ic_droplet, s(R.string.row_accent), accentName(acc), null, true,
                new View.OnClickListener() {
                    public void onClick(View v) {
                        choiceDialog(R.string.row_accent,
                                new String[]{s(R.string.accent_blue), s(R.string.accent_green), s(R.string.accent_orange), s(R.string.accent_purple)}, acc,
                                new Choice() {
                                    public void pick(int i) {
                                        Prefs.setAccent(MainActivity.this, i);
                                        rebuildKeepingPlace();
                                    }
                                });
                    }
                }));
        String curLang = Prefs.language(this);
        final int langSel = curLang.equals("ar") ? 0 : curLang.equals("en") ? 1 : 2;
        body.addView(flatRow(R.drawable.ic_globe, s(R.string.row_language), langName(langSel), null, true,
                new View.OnClickListener() {
                    public void onClick(View v) {
                        choiceDialog(R.string.row_language,
                                new String[]{s(R.string.lang_ar), s(R.string.lang_en), s(R.string.lang_system)}, langSel,
                                new Choice() {
                                    public void pick(int i) {
                                        Prefs.setLanguage(MainActivity.this, i == 0 ? "ar" : i == 1 ? "en" : "system");
                                        rebuildKeepingPlace();
                                    }
                                });
                    }
                }));

        // ---- behaviour
        body.addView(sectionHeader(R.string.sec_customization));
        final int currentPair = Prefs.fontPair(this);
        body.addView(flatRow(R.drawable.ic_edit, s(R.string.row_font), fontPairName(currentPair), null, true,
                new View.OnClickListener() {
                    public void onClick(View v) {
                        String[] names = {s(R.string.pair_1), s(R.string.pair_2), s(R.string.pair_3), s(R.string.pair_4)};
                        choiceDialog(R.string.row_font, names, Prefs.fontPair(MainActivity.this), new Choice() {
                            public void pick(int i) {
                                Prefs.setFontPair(MainActivity.this, i);
                                rebuildKeepingPlace();
                            }
                        });
                    }
                }));
        IosSwitch searchToggle = new IosSwitch(this, Prefs.showSearch(this));
        searchToggle.setListener(new IosSwitch.Listener() {
            public void onChanged(boolean on) { Prefs.setShowSearch(MainActivity.this, on); }
        });
        body.addView(flatRow(R.drawable.ic_search, s(R.string.row_search), (String) null, searchToggle, false, null));

        final IosSwitch recToggle = new IosSwitch(this, Prefs.skipRecordings(this));
        recInfo = Fmt.text(this, "", 13, Fmt.MUTED, false);
        recInfo.setSingleLine(true);
        recInfo.setEllipsize(android.text.TextUtils.TruncateAt.END);
        recToggle.setListener(new IosSwitch.Listener() {
            public void onChanged(boolean on) {
                Prefs.setSkipRecordings(MainActivity.this, on);
                updateRecUi();
                reload();
            }
        });
        body.addView(flatRow(R.drawable.ic_mic, s(R.string.row_rec), recInfo, recToggle, false,
                new View.OnClickListener() {
                    public void onClick(View v) { showHiddenRecordings(); }
                }));

        final IosSwitch minToggle = new IosSwitch(this, Prefs.minSizeOn(this));
        minToggle.setListener(new IosSwitch.Listener() {
            public void onChanged(boolean on) {
                Prefs.setMinSizeOn(MainActivity.this, on);
                updateSizeUi();
                reload();
            }
        });
        LinearLayout sizeSupport = new LinearLayout(this);
        sizeSupport.setOrientation(LinearLayout.HORIZONTAL);
        sizeSupport.setGravity(Gravity.CENTER_VERTICAL);
        sizeValue = Fmt.text(this, getString(R.string.min_size_value, Prefs.minSizeKb(this)), 13, Fmt.MUTED, false);
        sizeValue.setSingleLine(true);
        sizeSupport.addView(sizeValue, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout st = stepper(sizeValue, 100, 0, new Runnable() {
            public void run() {
                if (minSizeHint != null) minSizeHint.setText(getString(R.string.min_size_hint, Prefs.minSizeKb(MainActivity.this)));
                reload();
            }
        });
        LinearLayout.LayoutParams stlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stlp.setMarginStart(Fmt.dp(this, 12));
        sizeSupport.addView(st, stlp);
        sizeStepRow = st;
        body.addView(flatRow(R.drawable.ic_filter, s(R.string.row_min), sizeSupport, minToggle, false, null));

        minSizeHint = Fmt.text(this, "", 13, Fmt.MUTED, false);
        minSizeHint.setPadding(Fmt.dp(this, 56), 0, Fmt.dp(this, 16), Fmt.dp(this, 8));
        body.addView(minSizeHint);
        minSizeInfo = Fmt.text(this, "", 13, Fmt.PRIMARY, true);
        minSizeInfo.setPadding(Fmt.dp(this, 56), 0, Fmt.dp(this, 16), Fmt.dp(this, 8));
        body.addView(minSizeInfo);

        body.addView(flatRow(R.drawable.ic_folder, s(R.string.row_folders), (String) null, null, true,
                new View.OnClickListener() {
                    public void onClick(View v) { pickFolderToExclude(); }
                }));
        exList = new LinearLayout(this);
        exList.setOrientation(LinearLayout.VERTICAL);
        body.addView(exList);

        IosSwitch soundsToggle = new IosSwitch(this, Prefs.skipSounds(this));
        soundsToggle.setListener(new IosSwitch.Listener() {
            public void onChanged(boolean on) {
                Prefs.setSkipSounds(MainActivity.this, on);
                reload();
            }
        });
        body.addView(flatRow(R.drawable.ic_bell, s(R.string.row_skip_sounds), s(R.string.skip_sounds_hint), soundsToggle, false, null));

        IosSwitch shortToggle = new IosSwitch(this, Prefs.skipShort(this));
        shortToggle.setListener(new IosSwitch.Listener() {
            public void onChanged(boolean on) {
                Prefs.setSkipShort(MainActivity.this, on);
                reload();
            }
        });
        body.addView(flatRow(R.drawable.ic_clock, s(R.string.row_skip_short), s(R.string.skip_short_hint), shortToggle, false, null));

        IosSwitch sortToggle = new IosSwitch(this, Prefs.rememberSort(this));
        sortToggle.setListener(new IosSwitch.Listener() {
            public void onChanged(boolean on) {
                Prefs.setRememberSort(MainActivity.this, on);
                reload();
            }
        });
        body.addView(flatRow(R.drawable.ic_sort, s(R.string.row_remember_sort), s(R.string.remember_sort_hint), sortToggle, false, null));

        // ---- sound: the equalizer rides on the player's own session
        body.addView(sectionHeader(R.string.sec_sound));
        body.addView(flatRow(R.drawable.ic_filter, s(R.string.row_equalizer),
                PlayerState.eqPreset < 0 ? s(R.string.eq_off) : s(R.string.eq_off), null, true,
                new View.OnClickListener() {
                    public void onClick(View v) { showEqualizer(); }
                }));

        // ---- editor
        body.addView(sectionHeader(R.string.sec_editor));
        IosSwitch simpleToggle = new IosSwitch(this, Prefs.simpleEditor(this));
        simpleToggle.setListener(new IosSwitch.Listener() {
            public void onChanged(boolean on) { Prefs.setSimpleEditor(MainActivity.this, on); }
        });
        body.addView(flatRow(R.drawable.ic_edit, s(R.string.row_simple_editor), s(R.string.simple_editor_hint), simpleToggle, false, null));

        IosSwitch roundToggle = new IosSwitch(this, Prefs.roundCovers(this));
        roundToggle.setListener(new IosSwitch.Listener() {
            public void onChanged(boolean on) {
                Prefs.setRoundCovers(MainActivity.this, on);
                reload();
            }
        });
        body.addView(flatRow(R.drawable.ic_circle, s(R.string.row_round_covers), s(R.string.round_covers_hint), roundToggle, false, null));

        // ---- updates: version, last check, a check button, the switch, and what it means
        body.addView(sectionHeader(R.string.sec_updates));
        String vName = "1.0";
        int vCode = 1;
        try {
            android.content.pm.PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
            if (pi.versionName != null) vName = pi.versionName;
            vCode = pi.versionCode;
        } catch (Throwable ignored) {
        }
        body.addView(flatRow(R.drawable.ic_info, s(R.string.row_installed),
                getString(R.string.installed_build_value, vName, vCode, s(R.string.build_id)), null, false, null));

        lastCheckedRow = flatRow(R.drawable.ic_clock, s(R.string.row_last_checked),
                Updates.relative(this, Prefs.lastChecked(this)), null, false, null);
        body.addView(lastCheckedRow);

        final TextView checkNow = Fmt.text(this, s(R.string.check_now), Fmt.T_FOOT, Fmt.PRIMARY, true);
        checkNow.setGravity(Gravity.CENTER);
        checkNow.setPadding(Fmt.dp(this, 14), Fmt.dp(this, 7), Fmt.dp(this, 14), Fmt.dp(this, 7));
        checkNow.setMinimumHeight(Fmt.dp(this, 48));
        checkNow.setGravity(Gravity.CENTER);
        checkNow.setBackground(Fmt.round(Fmt.CHIP, 9, this));
        Fmt.pressable(checkNow);
        checkNow.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                // In place: no browser unless he taps update in the dialog.
                checkNow.setText(s(R.string.update_checking));
                checkNow.setEnabled(false);
                Updates.check(MainActivity.this, new Updates.Callback() {
                    public void done(final String tag) {
                        runOnUiThread(new Runnable() {
                            public void run() {
                                checkNow.setText(s(R.string.check_now));
                                checkNow.setEnabled(true);
                                refreshLastChecked();
                                if (tag == null) {
                                    showCheckResultDialog(s(R.string.update_check_failed));
                                    return;
                                }
                                String installed = installedVersion();
                                if (Updates.isNewer(tag, installed)) {
                                    updateDialogTries = 0;
                                    showUpdateDialog(tag);
                                } else {
                                    showCheckResultDialog(getString(R.string.update_latest, installed));
                                }
                            }
                        });
                    }
                });
            }
        });
        body.addView(flatRow(R.drawable.ic_globe, s(R.string.row_look_for_update), (String) null, checkNow, false, null));


        IosSwitch updatesToggle = new IosSwitch(this, Prefs.updatesOn(this));
        updatesToggle.setListener(new IosSwitch.Listener() {
            public void onChanged(boolean on) {
                Prefs.setUpdatesOn(MainActivity.this, on);
                UpdateScheduler.sync(MainActivity.this);
                if (on) askNotificationPermission();
                refreshLastChecked();
            }
        });
        body.addView(flatRow(R.drawable.ic_bell, s(R.string.row_tell_updates), (String) null, updatesToggle, false, null));

        TextView updatesHint = Fmt.text(this, s(R.string.updates_hint), Fmt.T_FOOT, Fmt.MUTED, false);
        updatesHint.setPadding(Fmt.dp(this, 16), Fmt.dp(this, 8), Fmt.dp(this, 16), Fmt.dp(this, 10));
        body.addView(updatesHint);

        refreshLastChecked();

        // ---- about: one row that opens the About screen; version and licences live in there
        body.addView(sectionHeader(R.string.sec_about));
        body.addView(flatRow(R.drawable.ic_info, s(R.string.sec_about), s(R.string.about_subtitle), null, true,
                new View.OnClickListener() {
                    public void onClick(View v) { openAbout(); }
                }));

        page.addView(body);
        sc.addView(page);
        FrameLayout frame = new FrameLayout(this);
        frame.addView(sc, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        FrameLayout bar = compactBar(title);
        frame.addView(bar, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Fmt.dp(this, 52), Gravity.TOP));
        attachCollapse(sc, bar);
        root.addView(frame, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        updateSizeUi();
        updateRecUi();
        refreshExclusions();
        return root;
    }

    // ------------------------------------------------------------ about screen

    /** The device's own presets, plus bass boost. Nothing here is invented. */
    private void showEqualizer() {
        final Sheet.Handle h = Sheet.open(this, s(R.string.row_equalizer));
        TextView off = Fmt.text(this, s(R.string.eq_off), Fmt.T_SUB,
                PlayerState.eqPreset < 0 ? Fmt.PRIMARY : Fmt.MUTED, true);
        off.setPadding(0, Fmt.dp(this, 14), 0, Fmt.dp(this, 14));
        off.setMinimumHeight(Fmt.dp(this, 48));
        off.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                h.dismiss();
                PlaybackService.send(MainActivity.this, PlaybackService.CMD_EQ, -1);
            }
        });
        Fmt.pressable(off);
        h.add(off);
        java.util.List<String> presets = PlaybackService.equalizerPresets(this);
        if (presets.isEmpty()) {
            TextView none = Fmt.text(this, s(R.string.eq_unavailable), Fmt.T_FOOT, Fmt.MUTED, false);
            none.setPadding(0, Fmt.dp(this, 10), 0, Fmt.dp(this, 10));
            h.add(none);
        }
        for (int i = 0; i < presets.size(); i++) {
            final int at = i;
            TextView t = Fmt.text(this, presets.get(i), Fmt.T_SUB,
                    PlayerState.eqPreset == i ? Fmt.PRIMARY : Fmt.TEXT, true);
            t.setPadding(0, Fmt.dp(this, 14), 0, Fmt.dp(this, 14));
            t.setMinimumHeight(Fmt.dp(this, 48));
            t.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    h.dismiss();
                    PlaybackService.send(MainActivity.this, PlaybackService.CMD_EQ, at);
                }
            });
            Fmt.pressable(t);
            h.add(t);
        }
        // Bass boost: three steps, because a slider in a sheet cannot be dragged anyway.
        final int[] steps = {0, 400, 800};
        for (int i = 0; i < steps.length; i++) {
            final int value = steps[i];
            String label = i == 0 ? s(R.string.bass_boost) + " \u2022 " + s(R.string.eq_off)
                    : s(R.string.bass_boost) + " \u2022 " + (i * 50) + "%";
            TextView t = Fmt.text(this, label, Fmt.T_SUB,
                    PlayerState.bassBoost == value ? Fmt.PRIMARY : Fmt.TEXT, true);
            t.setPadding(0, Fmt.dp(this, 14), 0, Fmt.dp(this, 14));
            t.setMinimumHeight(Fmt.dp(this, 48));
            t.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    h.dismiss();
                    PlaybackService.send(MainActivity.this, PlaybackService.CMD_BASS, value);
                }
            });
            Fmt.pressable(t);
            h.add(t);
        }
        h.dialog.show();
    }

    /** The answer to "check now" when there is nothing to do about it, in the same shape as the update dialog. */
    private void showCheckResultDialog(String message) {
        if (isFinishing()) return;
        android.app.AlertDialog dlg = new android.app.AlertDialog.Builder(this)
                .setTitle(s(R.string.sec_updates))
                .setMessage(message)
                .setPositiveButton(s(R.string.ok), null)
                .create();
        dlg.show();
        tintDialog(dlg);
    }

    /** Android 13 and up needs this at runtime. A refusal costs the notification, nothing else. */
    private void askNotificationPermission() {
        if (Build.VERSION.SDK_INT < 33) return;
        if (checkSelfPermission("android.permission.POST_NOTIFICATIONS") == PackageManager.PERMISSION_GRANTED) return;
        try {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 20);
        } catch (Throwable ignored) {
        }
    }

    /** Every time the app opens, and only when he wants to hear about updates. No gate. */
    private void checkOnOpen() {
        if (!Prefs.updatesOn(this)) return;
        Updates.check(this, new Updates.Callback() {
            public void done(final String tag) {
                if (tag == null) return;
                runOnUiThread(new Runnable() {
                    public void run() {
                        refreshLastChecked();
                        if (Updates.isNewer(tag, installedVersion())) {
                            updateDialogTries = 0;
                            showUpdateDialog(tag);
                        }
                    }
                });
            }
        });
    }

    /**
     * A real modal, once per launch while the update is still there. "Later" only closes it for
     * this run. It waits for the window rather than stacking on top of another dialog.
     */
    private void showUpdateDialog(final String tag) {
        if (isFinishing() || !Prefs.updatesOn(this)) return;
        if (!hasWindowFocus() && updateDialogTries < 3) {
            updateDialogTries++;
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(new Runnable() {
                public void run() { showUpdateDialog(tag); }
            }, 1500);
            return;
        }
        android.app.AlertDialog dlg = new android.app.AlertDialog.Builder(this)
                .setTitle(s(R.string.update_available_title))
                .setMessage(getString(R.string.update_available_body, tag))
                .setPositiveButton(s(R.string.update_now), new android.content.DialogInterface.OnClickListener() {
                    public void onClick(android.content.DialogInterface d, int w) { openReleasesPage(); }
                })
                .setNegativeButton(s(R.string.update_later), null)
                .create();
        dlg.show();
        tintDialog(dlg);
    }

    private void openReleasesPage() {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(Updates.RELEASES_PAGE));
            startActivity(i);
        } catch (Throwable t) {
            Toast.makeText(this, Updates.RELEASES_PAGE, Toast.LENGTH_LONG).show();
        }
    }

    /** The last-check line, read from what is stored. */
    private String installedVersion() {
        try {
            android.content.pm.PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
            if (pi.versionName != null) return pi.versionName;
        } catch (Throwable ignored) {
        }
        return "1.0";
    }

    private void refreshLastChecked() {
        if (lastCheckedRow == null) return;
        // flatRow keeps the supporting text as the second child of its text column.
        TextView sub = findSubtitle(lastCheckedRow);
        if (sub != null) sub.setText(Updates.relative(this, Prefs.lastChecked(this)));
    }

    private TextView findSubtitle(LinearLayout row) {
        for (int i = 0; i < row.getChildCount(); i++) {
            View ch = row.getChildAt(i);
            if (ch instanceof LinearLayout) {
                LinearLayout col = (LinearLayout) ch;
                for (int k = 0; k < col.getChildCount(); k++) {
                    if (k == 1 && col.getChildAt(k) instanceof TextView) return (TextView) col.getChildAt(k);
                }
            }
        }
        return null;
    }

    /** Rebuilds every screen for a new look, then puts him back on the row he just tapped. */
    private void rebuildKeepingPlace() {
        pendingTab = tab;
        pendingScroll = settingsScroll == null ? -1 : settingsScroll.getScrollY();
        recreate();
    }

    private void openAbout() {
        aboutOpen = true;
        errorsOpen = false;
        content.removeAllViews();
        content.addView(buildAboutScreen(),
                new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void openErrors() {
        aboutOpen = true;
        errorsOpen = true;
        content.removeAllViews();
        content.addView(buildErrorsScreen(),
                new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    /** A full screen under a plain bar: back arrow on the leading edge, title in the middle. */
    private View screenFrame(int titleRes, LinearLayout page, View.OnClickListener back) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Fmt.BG);
        root.setLayoutDirection(LocaleHelper.direction(this));

        FrameLayout bar = new FrameLayout(this);
        bar.setBackgroundColor(Fmt.BG);
        android.widget.ImageButton b = new android.widget.ImageButton(this);
        b.setImageResource(LocaleHelper.isRtl(this) ? R.drawable.ic_chevron_right : R.drawable.ic_chevron_left);
        b.setColorFilter(Fmt.PRIMARY);
        b.setBackgroundColor(0x00000000);
        b.setPadding(Fmt.dp(this, 10), Fmt.dp(this, 10), Fmt.dp(this, 10), Fmt.dp(this, 10));
        b.setContentDescription(s(R.string.back));
        b.setOnClickListener(back);
        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(Fmt.dp(this, 48), Fmt.dp(this, 48),
                Gravity.CENTER_VERTICAL);
        bp.gravity = Gravity.START | Gravity.CENTER_VERTICAL;
        bp.setMarginStart(Fmt.dp(this, 6));
        bar.addView(b, bp);
        TextView title = Fmt.text(this, s(titleRes), 17, Fmt.TEXT, true);
        title.setGravity(Gravity.CENTER);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        FrameLayout.LayoutParams tp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL);
        tp.setMarginStart(Fmt.dp(this, 60));
        tp.setMarginEnd(Fmt.dp(this, 60));
        bar.addView(title, tp);
        root.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Fmt.dp(this, 52)));

        ScrollView sc = new ScrollView(this);
        sc.setFillViewport(true);
        sc.addView(page);
        root.addView(sc, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return root;
    }

    private View buildAboutScreen() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(Fmt.dp(this, 20), Fmt.dp(this, 12), Fmt.dp(this, 20), Fmt.dp(this, 28));

        ImageView icon = new ImageView(this);
        icon.setImageResource(R.mipmap.ic_launcher);
        icon.setClipToOutline(true);
        icon.setOutlineProvider(new android.view.ViewOutlineProvider() {
            public void getOutline(View v, android.graphics.Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), v.getWidth() * 0.235f);
            }
        });
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(Fmt.dp(this, 76), Fmt.dp(this, 76));
        ip.gravity = Gravity.CENTER_HORIZONTAL;
        page.addView(icon, ip);

        TextView name = Fmt.text(this, s(R.string.app_name), Fmt.T_LARGE, Fmt.TEXT, true);
        name.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        np.topMargin = Fmt.dp(this, 16);
        page.addView(name, np);

        TextView sub = Fmt.text(this, s(R.string.about_subtitle), Fmt.T_SUB, Fmt.MUTED, false);
        sub.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.topMargin = Fmt.dp(this, 4);
        page.addView(sub, sp);

        String versionName = "1.0";
        int versionCode = 1;
        try {
            android.content.pm.PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
            if (pi.versionName != null) versionName = pi.versionName;
            versionCode = pi.versionCode;
        } catch (Throwable ignored) {
        }
        TextView pill = Fmt.text(this, getString(R.string.about_version, versionName, versionCode),
                Fmt.T_SUB, Fmt.PRIMARY, true);
        pill.setGravity(Gravity.CENTER);
        pill.setBackground(Fmt.round(Fmt.CHIP, 14, this));
        pill.setPadding(0, Fmt.dp(this, 12), 0, Fmt.dp(this, 12));
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        pp.topMargin = Fmt.dp(this, 18);
        page.addView(pill, pp);

        String creditName = s(R.string.about_author_name);
        String credit = getString(R.string.about_author, creditName);
        android.text.SpannableString creditSpan = new android.text.SpannableString(credit);
        int nameAt = credit.indexOf(creditName);
        if (nameAt >= 0) {
            creditSpan.setSpan(new android.text.style.ForegroundColorSpan(Fmt.PRIMARY),
                    nameAt, nameAt + creditName.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        TextView author = Fmt.text(this, credit, Fmt.T_FOOT, Fmt.MUTED, false);
        author.setText(creditSpan);
        Fonts.apply(author, creditSpan, 0);
        author.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        ap.topMargin = Fmt.dp(this, 14);
        page.addView(author, ap);

        LinearLayout facts = aboutCard();
        facts.addView(aboutRow(s(R.string.about_row_formats), s(R.string.about_formats_value), false));
        facts.addView(aboutRow(s(R.string.about_row_account), s(R.string.about_account_value), true));
        facts.addView(aboutRow(s(R.string.about_row_cover), s(R.string.about_cover_value), true));
        facts.addView(aboutRow(s(R.string.about_row_playlists), s(R.string.about_playlists_value), true));
        facts.addView(aboutRow(s(R.string.about_row_backups), s(R.string.about_backups_value), true));
        page.addView(facts, cardParams(18));

        page.addView(errorsCard(), cardParams(18));

        LinearLayout licences = aboutCard();
        licences.addView(aboutRow(s(R.string.row_licences), null, false, new View.OnClickListener() {
            public void onClick(View v) {
                android.app.AlertDialog dlg = new android.app.AlertDialog.Builder(MainActivity.this)
                        .setTitle(s(R.string.row_licences))
                        .setMessage(s(R.string.licences_body))
                        .setPositiveButton(s(R.string.ok), null)
                        .create();
                dlg.show();
                tintDialog(dlg);
            }
        }));
        page.addView(licences, cardParams(12));

        return screenFrame(R.string.sec_about, page, new View.OnClickListener() {
            public void onClick(View v) { goBack(); }
        });
    }

    private LinearLayout aboutCard() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(Fmt.round(Fmt.CARD, 12, this));
        c.setPadding(Fmt.dp(this, 16), Fmt.dp(this, 2), Fmt.dp(this, 16), Fmt.dp(this, 2));
        return c;
    }

    private LinearLayout.LayoutParams cardParams(int topDp) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = Fmt.dp(this, topDp);
        return p;
    }

    private View aboutRow(String label, String value, boolean divider) {
        return aboutRow(label, value, divider, null);
    }

    /** Label on one side, value on the other; a long value wraps instead of being cut. */
    private View aboutRow(String label, String value, boolean divider, View.OnClickListener click) {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);

        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, Fmt.dp(this, 13), 0, Fmt.dp(this, 13));
        TextView l = Fmt.text(this, label, Fmt.T_SUB, value == null ? Fmt.TEXT : Fmt.MUTED, value == null);
        r.addView(l, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        if (value != null) {
            TextView v = Fmt.text(this, value, Fmt.T_SUB, Fmt.TEXT, false);
            v.setGravity(LocaleHelper.isRtl(this) ? Gravity.LEFT : Gravity.RIGHT);
            v.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_END);
            LinearLayout.LayoutParams vp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            vp.setMarginStart(Fmt.dp(this, 16));
            r.addView(v, vp);
        }
        if (click != null) {
            r.setOnClickListener(click);
            r.setMinimumHeight(Fmt.dp(this, 48));
            Fmt.pressable(r);
            android.widget.ImageView ch = chevron();
            r.addView(ch, new LinearLayout.LayoutParams(Fmt.dp(this, 20), Fmt.dp(this, 20)));
        }
        wrap.addView(r);
        if (divider) {
            View line = new View(this);
            line.setBackgroundColor(Fmt.LINE);
            wrap.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Fmt.dp(this, 0.5f))));
        }
        return wrap;
    }

    private View errorsCard() {
        LinearLayout card = aboutCard();
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Fmt.dp(this, 14), 0, Fmt.dp(this, 14));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView title = Fmt.text(this, s(R.string.errors_card_title), Fmt.T_BODY, Fmt.TEXT, true);
        col.addView(title);
        final int n = ErrorLog.count(this);
        TextView countLine = Fmt.text(this,
                n == 0 ? s(R.string.errors_empty) : getResources().getQuantityString(R.plurals.errors_count, n, n),
                Fmt.T_FOOT, Fmt.MUTED, false);
        countLine.setPadding(0, Fmt.dp(this, 3), 0, 0);
        col.addView(countLine);
        row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView open = Fmt.text(this, s(R.string.errors_open), Fmt.T_SUB, Fmt.PRIMARY, true);
        open.setGravity(Gravity.CENTER);
        open.setPadding(Fmt.dp(this, 16), Fmt.dp(this, 7), Fmt.dp(this, 16), Fmt.dp(this, 7));
        open.setMinimumHeight(Fmt.dp(this, 48));
        open.setBackground(Fmt.round(Fmt.CHIP, 10, this));
        Fmt.pressable(open);
        open.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openErrors(); }
        });
        row.addView(open, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        card.addView(row);
        return card;
    }

    private View buildErrorsScreen() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(Fmt.dp(this, 20), Fmt.dp(this, 12), Fmt.dp(this, 20), Fmt.dp(this, 28));

        final java.util.List<ErrorLog.Entry> entries = ErrorLog.list(this);
        if (entries.isEmpty()) {
            TextView none = Fmt.text(this, s(R.string.errors_empty), Fmt.T_SUB, Fmt.MUTED, false);
            none.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            np.topMargin = Fmt.dp(this, 40);
            page.addView(none, np);
        } else {
            LinearLayout card = aboutCard();
            for (int i = 0; i < entries.size(); i++) {
                ErrorLog.Entry e = entries.get(i);
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.VERTICAL);
                row.setPadding(0, Fmt.dp(this, 12), 0, Fmt.dp(this, 12));
                TextView m = Fmt.text(this, e.message, Fmt.T_SUB, Fmt.TEXT, false);
                row.addView(m);
                String where = e.screen;
                TextView meta = Fmt.text(this, where.length() == 0 ? ErrorLog.when(e.time) : where + " • " + ErrorLog.when(e.time),
                        Fmt.T_FOOT, Fmt.MUTED, false);
                meta.setPadding(0, Fmt.dp(this, 3), 0, 0);
                row.addView(meta);
                card.addView(row);
                if (i < entries.size() - 1) {
                    View line = new View(this);
                    line.setBackgroundColor(Fmt.LINE);
                    card.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Fmt.dp(this, 0.5f))));
                }
            }
            page.addView(card);

            TextView clear = Fmt.text(this, s(R.string.errors_clear_all), Fmt.T_BODY, Fmt.PRIMARY, true);
            clear.setGravity(Gravity.CENTER);
            clear.setPadding(0, Fmt.dp(this, 14), 0, Fmt.dp(this, 14));
            clear.setBackground(Fmt.round(Fmt.SOFT, 12, this));
            clear.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    ErrorLog.clear(MainActivity.this);
                    Toast.makeText(MainActivity.this, s(R.string.errors_cleared), Toast.LENGTH_SHORT).show();
                    openAbout();
                }
            });
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            cp.topMargin = Fmt.dp(this, 18);
            page.addView(clear, cp);
        }

        return screenFrame(R.string.errors_card_title, page, new View.OnClickListener() {
            public void onClick(View v) { goBack(); }
        });
    }

    private interface Choice { void pick(int index); }

    /** Centred dialog with radio options and Cancel/OK, the way a settings choice should open. */
    private void choiceDialog(int titleRes, String[] items, int selected, final Choice cb) {
        final int[] chosen = {selected};
        final android.app.AlertDialog dlg = new android.app.AlertDialog.Builder(this)
                .setTitle(s(titleRes))
                .setSingleChoiceItems(items, selected, new android.content.DialogInterface.OnClickListener() {
                    public void onClick(android.content.DialogInterface d, int which) { chosen[0] = which; }
                })
                .setNegativeButton(s(R.string.cancel), null)
                .setPositiveButton(s(R.string.ok), new android.content.DialogInterface.OnClickListener() {
                    public void onClick(android.content.DialogInterface d, int which) {
                        if (chosen[0] >= 0) cb.pick(chosen[0]);
                    }
                })
                .create();
        dlg.show();
        tintDialog(dlg);
    }

    /** Puts the app's accent on a dialog's buttons and radio dots instead of the system theme's. */
    private void tintDialog(final android.app.AlertDialog dlg) {
        if (dlg.getButton(android.app.AlertDialog.BUTTON_POSITIVE) != null) {
            dlg.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setTextColor(Fmt.PRIMARY);
        }
        if (dlg.getButton(android.app.AlertDialog.BUTTON_NEGATIVE) != null) {
            dlg.getButton(android.app.AlertDialog.BUTTON_NEGATIVE).setTextColor(Fmt.PRIMARY);
        }
        final android.widget.ListView lv = dlg.getListView();
        if (lv == null) return;
        lv.post(new Runnable() {
            public void run() {
                for (int i = 0; i < lv.getChildCount(); i++) {
                    View ch = lv.getChildAt(i);
                    if (ch instanceof android.widget.CheckedTextView) {
                        ((android.widget.CheckedTextView) ch).setCheckMarkTintList(
                                android.content.res.ColorStateList.valueOf(Fmt.PRIMARY));
                    }
                }
            }
        });
    }

    private String fontPairName(int i) {
        int[] names = {R.string.pair_1, R.string.pair_2, R.string.pair_3, R.string.pair_4};
        return s(names[i < 0 || i >= names.length ? Fonts.DEFAULT_PAIR : i]);
    }

    private String themeName(int mode) {
        return s(mode == 1 ? R.string.theme_light : mode == 2 ? R.string.theme_dark : R.string.theme_system);
    }

    private String accentName(int i) {
        return s(i == 1 ? R.string.accent_green : i == 2 ? R.string.accent_orange : i == 3 ? R.string.accent_purple : R.string.accent_blue);
    }

    private String langName(int i) {
        return s(i == 0 ? R.string.lang_ar : i == 1 ? R.string.lang_en : R.string.lang_system);
    }

    /** Bold accent header with a hairline under it; sections sit flat on the page. */
    private View sectionHeader(int titleRes) {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        TextView t = Fmt.text(this, s(titleRes), 14, Fmt.PRIMARY, true);
        t.setPadding(Fmt.dp(this, 16), Fmt.dp(this, 22), Fmt.dp(this, 16), Fmt.dp(this, 6));
        wrap.addView(t);
        View line = new View(this);
        line.setBackgroundColor(Fmt.LINE);
        wrap.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Fmt.dp(this, 0.5f))));
        return wrap;
    }

    private LinearLayout flatRow(int iconRes, String title, String support, View trailing, boolean chevron, View.OnClickListener click) {
        TextView sub = null;
        if (support != null) {
            sub = Fmt.text(this, support, 13, Fmt.MUTED, false);
        }
        return flatRow(iconRes, title, sub, trailing, chevron, click);
    }

    /** One flat list row: 24dp leading icon, headline over an optional supporting line, trailing control. */
    private LinearLayout flatRow(int iconRes, String title, View supportView, View trailing, boolean chevron, View.OnClickListener click) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        // A trailing control sits on the headline's line, with the supporting text hanging below it.
        r.setGravity(trailing != null ? Gravity.TOP : Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(Fmt.dp(this, 56));
        r.setPadding(Fmt.dp(this, 16), Fmt.dp(this, 12), Fmt.dp(this, 16), Fmt.dp(this, 12));

        android.widget.ImageView icon = new android.widget.ImageView(this);
        icon.setImageResource(iconRes);
        icon.setColorFilter(Fmt.MUTED);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(Fmt.dp(this, 24), Fmt.dp(this, 24));
        ilp.setMarginEnd(Fmt.dp(this, 16));
        if (trailing != null) ilp.topMargin = Fmt.dp(this, 4);
        r.addView(icon, ilp);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView head = Fmt.text(this, title, 16, Fmt.TEXT, true);
        head.setSingleLine(true);
        head.setEllipsize(android.text.TextUtils.TruncateAt.END);
        col.addView(head);
        if (supportView != null) {
            supportView.setPadding(0, Fmt.dp(this, 2), 0, 0);
            col.addView(supportView);
        }
        LinearLayout.LayoutParams clp2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (trailing != null) clp2.topMargin = Fmt.dp(this, 4);
        r.addView(col, clp2);

        if (trailing != null) {
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tlp.setMarginStart(Fmt.dp(this, 12));
            r.addView(trailing, tlp);
        }
        if (chevron) {
            android.widget.ImageView c = new android.widget.ImageView(this);
            c.setImageResource(LocaleHelper.isRtl(this) ? R.drawable.ic_chevron_left : R.drawable.ic_chevron_right);
            c.setColorFilter(Fmt.MUTED);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(Fmt.dp(this, 20), Fmt.dp(this, 20));
            clp.setMarginStart(Fmt.dp(this, 12));
            r.addView(c, clp);
        }
        if (click != null) {
            r.setOnClickListener(click);
            Fmt.pressable(r);
        }
        return r;
    }

    private void updateRecUi() {
        if (recInfo == null) return;
        boolean on = Prefs.skipRecordings(this);
        recInfo.setText(on ? getResources().getQuantityString(R.plurals.skip_rec_count, hiddenRecs, hiddenRecs) : s(R.string.skip_rec_hint));
    }

    /** The list of recordings the switch is hiding, each with a way back. */
    private void showHiddenRecordings() {
        final Sheet.Handle h = Sheet.open(this, s(R.string.skip_rec_title));
        if (hiddenRecList.isEmpty()) {
            TextView none = Fmt.text(this, s(R.string.skip_rec_none), 15, Fmt.MUTED, false);
            none.setGravity(LocaleHelper.isRtl(this) ? Gravity.RIGHT : Gravity.LEFT);
            none.setPadding(0, Fmt.dp(this, 12), 0, Fmt.dp(this, 12));
            h.add(none);
        }
        for (final AudioRepo.Item it : new ArrayList<AudioRepo.Item>(hiddenRecList)) {
            LinearLayout r = new LinearLayout(this);
            r.setOrientation(LinearLayout.HORIZONTAL);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(0, Fmt.dp(this, 10), 0, Fmt.dp(this, 10));
            TextView name = Fmt.text(this, it.title, 15, Fmt.TEXT, false);
            name.setGravity(LocaleHelper.isRtl(this) ? Gravity.RIGHT : Gravity.LEFT);
            name.setSingleLine(true);
            name.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
            r.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView back = Fmt.text(this, s(R.string.restore_item), 15, Fmt.PRIMARY, true);
            back.setPadding(Fmt.dp(this, 12), Fmt.dp(this, 4), 0, Fmt.dp(this, 4));
            back.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    Set<String> kept = Prefs.recordingKept(MainActivity.this);
                    kept.add(it.path);
                    Prefs.setRecordingKept(MainActivity.this, kept);
                    h.dismiss();
                    load();
                }
            });
            r.addView(back);
            h.add(r);
        }
        h.dialog.show();
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(Fmt.round(Fmt.CARD, 12, this));
        c.setClipToOutline(true);
        c.setOutlineProvider(android.view.ViewOutlineProvider.BACKGROUND);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Fmt.dp(this, 12);
        c.setLayoutParams(lp);
        return c;
    }

    private void refreshExclusions() {
        if (exList == null) return;
        exList.removeAllViews();
        Set<String> dirs = Prefs.excludedDirs(this);
        Set<String> files = Prefs.excludedFiles(this);
        if (dirs.isEmpty() && files.isEmpty()) {
            divider(exList);
            TextView none = Fmt.text(this, s(R.string.nothing_excluded), 15, Fmt.MUTED, false);
            none.setPadding(Fmt.dp(this, 16), Fmt.dp(this, 12), Fmt.dp(this, 16), Fmt.dp(this, 14));
            exList.addView(none);
            return;
        }
        for (final String d : dirs) addExclusionRow(d, true);
        for (final String f : files) addExclusionRow(f, false);
    }

    private void addExclusionRow(final String path, final boolean isDir) {
        if (exList.getChildCount() > 0) divider(exList);
        String base = path.substring(path.lastIndexOf('/') + 1);
        String label = isDir ? getString(R.string.dir_label, base) : getString(R.string.file_label, base);
        TextView back = Fmt.text(this, s(R.string.restore), 15, Fmt.PRIMARY, true);
        back.setPadding(Fmt.dp(this, 10), Fmt.dp(this, 4), 0, Fmt.dp(this, 4));
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (isDir) {
                    Set<String> s = Prefs.excludedDirs(MainActivity.this);
                    s.remove(path);
                    Prefs.setExcludedDirs(MainActivity.this, s);
                } else {
                    Set<String> s = Prefs.excludedFiles(MainActivity.this);
                    s.remove(path);
                    Prefs.setExcludedFiles(MainActivity.this, s);
                }
                refreshExclusions();
                reload();
            }
        });
        LinearLayout row = row(label, back, Fmt.TEXT, false);
        exList.addView(row);
    }

    private void pickFolderToExclude() {
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
            startActivityForResult(i, 61);
        } catch (Throwable t) {
            Toast.makeText(this, s(R.string.no_file_picker), Toast.LENGTH_SHORT).show();
        }
    }

    private TextView smallButton(String label, boolean primary) {
        TextView b = Fmt.text(this, label, Fmt.T_FOOT, primary ? 0xFFFFFFFF : Fmt.MUTED, true);
        b.setGravity(Gravity.CENTER);
        b.setPadding(Fmt.dp(this, 16), 0, Fmt.dp(this, 16), 0);
        b.setClickable(true);
        b.setBackground(primary ? Fmt.round(Fmt.PRIMARY, 10, this) : Fmt.roundStroke(Fmt.FIELD, 10, Fmt.LINE, 1, this));
        Fmt.pressable(b);
        return b;
    }

    private EditText addField(LinearLayout parent, String label) {
        TextView l = Fmt.text(this, label, 13, Fmt.MUTED, false);
        l.setPadding(Fmt.dp(this, 2), Fmt.dp(this, 10), Fmt.dp(this, 2), 0);
        parent.addView(l);
        EditText e = new EditText(this);
        Fonts.apply(e, "", 0);
        e.setTextSize(16);
        e.setTextColor(Fmt.TEXT);
        e.setSingleLine(true);
        e.setBackground(Fmt.roundStroke(Fmt.FIELD, 10, Fmt.LINE, 1, this));
        e.setPadding(Fmt.dp(this, 12), Fmt.dp(this, 8), Fmt.dp(this, 12), Fmt.dp(this, 8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Fmt.dp(this, 4);
        parent.addView(e, lp);
        return e;
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == 51 && res == RESULT_OK && data != null && data.getData() != null) {
            // A full photo is megabytes: reading, scaling and re-encoding it belongs off the
            // thread that draws the screen.
            final Uri picked = data.getData();
            if (bCoverHint != null) bCoverHint.setText(s(R.string.reading_file));
            new Thread(new Runnable() {
                public void run() {
                    byte[] b = null;
                    String err = null;
                    try {
                        b = shrink(readAll(picked));
                    } catch (Throwable t) {
                        err = String.valueOf(t.getMessage());
                    }
                    final byte[] fb = b;
                    final String fe = err;
                    runOnUiThread(new Runnable() {
                        public void run() {
                            if (fb == null || fb.length == 0) {
                                if (bCoverHint != null) bCoverHint.setText(s(R.string.cover_keep));
                                Toast.makeText(MainActivity.this, getString(R.string.image_error, String.valueOf(fe)), Toast.LENGTH_LONG).show();
                                return;
                            }
                            bCoverBytes = fb;
                            bCoverMime = com.aly.audiotagger.core.TagEngine.mimeOf(fb);
                            bRemoveCover = false;
                            Bitmap bm = BitmapFactory.decodeByteArray(fb, 0, fb.length);
                            if (bm != null) {
                                bCover.setBackground(null);
                                bCover.clearColorFilter();
                                bCover.setPadding(0, 0, 0, 0);
                                bCover.setImageBitmap(bm);
                            }
                            bCoverHint.setText(getString(R.string.cover_all_hint, fb.length / 1024));
                        }
                    });
                }
            }).start();
        }
        if (req == REQ_WRITE_BATCH || req == REQ_WRITE_COVERS) {
            if (res != RESULT_OK) {
                Toast.makeText(this, s(R.string.write_denied_status), Toast.LENGTH_LONG).show();
                ErrorLog.add(this, s(R.string.screen_permissions), s(R.string.write_denied_status));
                return;
            }
            if (req == REQ_WRITE_BATCH) runBatchNow();
            else fetchBatchCoversNow(coverRunButton);
            return;
        }
        if (req == 61 && res == RESULT_OK && data != null && data.getData() != null) {
            String path = pathFromTreeUri(data.getData());
            if (path == null) {
                Toast.makeText(this, s(R.string.folder_path_failed), Toast.LENGTH_LONG).show();
                return;
            }
            Set<String> s = Prefs.excludedDirs(this);
            s.add(path);
            Prefs.setExcludedDirs(this, s);
            refreshExclusions();
            reload();
            Toast.makeText(this, s(R.string.folder_excluded), Toast.LENGTH_SHORT).show();
        }
    }

    /** primary:Music/Recordings -> /storage/emulated/0/Music/Recordings */
    private String pathFromTreeUri(Uri uri) {
        try {
            String docId = android.provider.DocumentsContract.getTreeDocumentId(uri);
            if (docId == null) return null;
            int colon = docId.indexOf(':');
            if (colon < 0) return null;
            String volume = docId.substring(0, colon);
            String rel = docId.substring(colon + 1);
            if (!"primary".equals(volume)) return null;
            String base = android.os.Environment.getExternalStorageDirectory().getAbsolutePath();
            return rel.isEmpty() ? base : base + "/" + rel;
        } catch (Throwable t) {
            return null;
        }
    }

    private byte[] readAll(Uri uri) throws Exception {
        InputStream in = getContentResolver().openInputStream(uri);
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[32 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            return bo.toByteArray();
        } finally {
            in.close();
        }
    }

    private byte[] shrink(byte[] src) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(src, 0, src.length, o);
            int sample = 1;
            int longest = Math.max(o.outWidth, o.outHeight);
            while (longest / sample > 1400) sample *= 2;
            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = sample;
            Bitmap bm = BitmapFactory.decodeByteArray(src, 0, src.length, o2);
            if (bm == null) return src;
            int w = bm.getWidth(), h = bm.getHeight();
            int max = Math.max(w, h);
            if (max > 1000) {
                float s = 1000f / max;
                bm = Bitmap.createScaledBitmap(bm, Math.round(w * s), Math.round(h * s), true);
            }
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            bm.compress(Bitmap.CompressFormat.JPEG, 90, bo);
            return bo.toByteArray();
        } catch (Throwable t) {
            return src;
        }
    }

    // ------------------------------------------------------------ data

    private volatile boolean loading;
    private boolean loadPending;
    private long lastLoadDoneAt;

    /**
     * Reading the library twice for one action was the rule before: a tab switch and the
     * resume that follows it both asked, and each started its own MediaStore query. One runs
     * at a time now, a repeat inside a quarter second is skipped, and a refresh asked for
     * while a query is in flight runs as soon as it lands instead of being lost.
     */
    private void load() {
        load(false);
    }

    /** A refresh that has to happen even if one just did: the tags may have changed. */
    private void reload() {
        load(true);
    }

    private void load(final boolean force) {
        if (!hasRead()) return;
        if (loading) { loadPending = true; return; }
        if (!force && System.currentTimeMillis() - lastLoadDoneAt < 400L) return;
        loading = true;
        new Thread(new Runnable() {
            public void run() {
                List<AudioRepo.Item> items = AudioRepo.load(MainActivity.this);
                final List<AudioRepo.Item> kept = new ArrayList<AudioRepo.Item>();
                final List<AudioRepo.Item> recs = new ArrayList<AudioRepo.Item>();
                int minKb = Prefs.minSizeOn(MainActivity.this) ? Prefs.minSizeKb(MainActivity.this) : 0;
                boolean skipRec = Prefs.skipRecordings(MainActivity.this);
                boolean skipSounds = Prefs.skipSounds(MainActivity.this);
                boolean skipShort = Prefs.skipShort(MainActivity.this);
                int shortSecs = Prefs.shortSeconds(MainActivity.this);
                Set<String> recKept = Prefs.recordingKept(MainActivity.this);
                int hidden = 0;
                int sounds = 0;
                int shorts = 0;
                for (AudioRepo.Item it : items) {
                    if (Prefs.isExcluded(MainActivity.this, it.path)) continue;
                    if (skipRec && Recordings.isRecording(it) && !recKept.contains(it.path)) { recs.add(it); continue; }
                    if (skipSounds && Recordings.isNotificationSound(it)) { sounds++; continue; }
                    if (skipShort && Recordings.isShort(it, shortSecs)) { shorts++; continue; }
                    if (minKb > 0 && it.size < (long) minKb * 1024L) { hidden++; continue; }
                    kept.add(it);
                }
                final int fhidden = hidden;
                final int fsounds = sounds;
                final int fshorts = shorts;
                final int frecs = recs.size();
                runOnUiThread(new Runnable() {
                    public void run() {
                        loading = false;
                        lastLoadDoneAt = System.currentTimeMillis();
                        if (loadPending) {
                            loadPending = false;
                            load(true);
                        }
                        hiddenBySize = fhidden;
                        hiddenSounds = fsounds;
                        hiddenShort = fshorts;
                        hiddenRecs = frecs;
                        hiddenRecList.clear();
                        hiddenRecList.addAll(recs);
                        updateRecUi();
                        all.clear();
                        all.addAll(kept);
                        if (minSizeInfo != null) minSizeInfo.setText(getString(R.string.min_size_hidden, hiddenBySize));
                        if (playlistId != 0) rebuildPlaylistItems();
                        filter(search == null ? "" : search.getText().toString());
                        scanCovers(new ArrayList<AudioRepo.Item>(kept));
                    }
                });
            }
        }).start();
    }

    private int scanGeneration = 0;

    /** Reads cover flags in the background, newest rows first, and refreshes counts as it goes. */
    private void scanCovers(final List<AudioRepo.Item> items) {
        final int gen = ++scanGeneration;
        new Thread(new Runnable() {
            public void run() {
                int sinceRefresh = 0;
                for (final AudioRepo.Item it : items) {
                    if (gen != scanGeneration) return;
                    if (AudioRepo.coverKnown(it.path, it.size)) continue;
                    it.hasCover = AudioRepo.realHasCover(it.path, it.size);
                    if (++sinceRefresh >= 20) {
                        sinceRefresh = 0;
                        refreshAfterScan(gen);
                    }
                }
                refreshAfterScan(gen);
            }
        }).start();
    }

    private void refreshAfterScan(final int gen) {
        runOnUiThread(new Runnable() {
            public void run() {
                if (gen == scanGeneration) filter(search == null ? "" : search.getText().toString());
            }
        });
    }

    private void filter(String q) {
        if (adapter == null) return;
        final java.util.List<AudioRepo.Item> src = playlistId != 0 ? playlistItems : all;
        // Arabic-aware: the letter shapes, the vowel marks and the definite article are forgiven.
        String s = q == null ? "" : q.trim();
        int noCover = 0, noTitle = 0, noArtist = 0;
        for (AudioRepo.Item it : src) {
            if (!it.hasCover) noCover++;
            if (it.title == null || it.title.trim().length() == 0) noTitle++;
            if (it.artist == null || it.artist.trim().length() == 0) noArtist++;
        }
        shown.clear();
        for (AudioRepo.Item it : src) {
            if ("cover".equals(quickFilter) && it.hasCover) continue;
            if ("title".equals(quickFilter) && it.title != null && it.title.trim().length() > 0) continue;
            if ("artist".equals(quickFilter) && it.artist != null && it.artist.trim().length() > 0) continue;
            if (s.length() == 0 || com.aly.audiotagger.core.ArabicText.contains(it.title, s)
                    || com.aly.audiotagger.core.ArabicText.contains(it.artist, s)
                    || com.aly.audiotagger.core.ArabicText.contains(it.album, s)) {
                shown.add(it);
            }
        }
        if (playlistId == 0) java.util.Collections.sort(shown, new java.util.Comparator<AudioRepo.Item>() {
            private final java.text.Collator col = com.aly.audiotagger.core.ArabicText.collator();
            public int compare(AudioRepo.Item a, AudioRepo.Item b) {
                String o = Prefs.sortOrder(MainActivity.this);
                String x, y;
                if ("artist".equals(o)) { x = a.artist; y = b.artist; }
                else if ("album".equals(o)) { x = a.album; y = b.album; }
                else if ("modified".equals(o)) { x = a.path; y = b.path; }
                else if ("duration".equals(o)) {
                    return Long.valueOf(a.duration).compareTo(Long.valueOf(b.duration));
                }
                else { x = a.title; y = b.title; }
                // Arabic order, not code-point order: otherwise the list comes out scrambled.
                return com.aly.audiotagger.core.ArabicText.compare(col, x, y);
            }
        });
        if ("favourites".equals(chipMode)) {
            for (int i = shown.size() - 1; i >= 0; i--) {
                if (!PlayerState.isFavourite(this, shown.get(i).path)) shown.remove(i);
            }
        }
        if ("top".equals(chipMode)) {
            java.util.Collections.sort(shown, new java.util.Comparator<AudioRepo.Item>() {
                public int compare(AudioRepo.Item a, AudioRepo.Item b) {
                    int x = PlayerState.plays(MainActivity.this, a.path);
                    int y = PlayerState.plays(MainActivity.this, b.path);
                    if (x != y) return y - x;
                    return com.aly.audiotagger.core.ArabicText.compare(
                            com.aly.audiotagger.core.ArabicText.collator(), a.title, b.title);
                }
            });
        }
        if (!"songs".equals(browseMode)) {
            if (openGroup != null) {
                for (int i = shown.size() - 1; i >= 0; i--) {
                    if (!openGroup.equals(groupKey(shown.get(i)))) shown.remove(i);
                }
            }
            buildGroups();
        } else {
            openGroup = null;
            groups.clear();
        }
        chipCount("all", all.size());
        chipCount("cover", noCover);
        chipCount("title", noTitle);
        chipCount("artist", noArtist);
        adapter.notifyDataSetChanged();
        int visible = grouping() ? groups.size() : shown.size();
        if (playlistId != 0) {
            count.setText(playlistName);
        } else if (openGroup != null) {
            count.setText(groupTitle(openGroup, null));
        } else {
            count.setText(all.isEmpty() ? "" : (shown.size() == all.size()
                    ? getResources().getQuantityString(R.plurals.file_count, all.size(), all.size())
                    : getResources().getQuantityString(R.plurals.file_count_filtered, all.size(), all.size(), shown.size())));
        }
        emptyBox.setVisibility(visible == 0 ? View.VISIBLE : View.GONE);
        if (emptySoundsHint != null) {
            String why = emptyReasons();
            emptySoundsHint.setText(why);
            emptySoundsHint.setVisibility(why.length() > 0 ? View.VISIBLE : View.GONE);
        }
        list.setVisibility(visible == 0 ? View.GONE : View.VISIBLE);
        if (groupBack != null) groupBack.setVisibility(openGroup == null ? View.GONE : View.VISIBLE);
        if (selBtn != null) selBtn.setVisibility(View.VISIBLE);
        refreshSelection();
    }

    /** Selects or clears every track in one album/artist/folder group. */
    private void toggleGroup(String key) {
        java.util.List<String> paths = new java.util.ArrayList<String>();
        for (AudioRepo.Item it : shown) {
            if (key.equals(groupKey(it))) paths.add(it.path);
        }
        if (paths.isEmpty()) return;
        if (selected.containsAll(paths)) selected.removeAll(paths);
        else selected.addAll(paths);
        refreshSelection();
    }

    private void chipCount(String key, int n) {
        TextView t = chips.get(key);
        if (t == null) return;
        int base = "all".equals(key) ? R.string.filter_all : "cover".equals(key) ? R.string.filter_no_cover
                : "title".equals(key) ? R.string.filter_no_title : R.string.filter_no_artist;
        t.setText(s(base) + " " + n);
        boolean on = key.equals(quickFilter);
        t.setTextColor(on ? Fmt.TEXT : Fmt.MUTED);
        t.setTypeface(null, on ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        t.setBackground(on ? Fmt.round(Fmt.CARD, 7, this) : null);
        t.setElevation(on ? Fmt.dp(this, 2) : 0);
    }

    private void updateSizeUi() {
        boolean on = Prefs.minSizeOn(this);
        if (sizeValue != null) sizeValue.setAlpha(on ? 1f : 0.35f);
        if (sizeStepRow != null) {
            sizeStepRow.setAlpha(on ? 1f : 0.35f);
            sizeStepRow.setEnabled(on);
            if (sizeStepRow instanceof ViewGroup) {
                ViewGroup g = (ViewGroup) sizeStepRow;
                for (int i = 0; i < g.getChildCount(); i++) g.getChildAt(i).setEnabled(on);
            }
        }
        if (minSizeHint != null) minSizeHint.setText(on ? getString(R.string.min_size_hint, Prefs.minSizeKb(this)) : s(R.string.min_size_off_hint));
        if (minSizeInfo != null) minSizeInfo.setVisibility(on ? View.VISIBLE : View.GONE);
    }

    private void pickSort() {
        final String[] keys = {"title", "artist", "album", "modified", "duration"};
        String[] labels = {s(R.string.sort_title), s(R.string.sort_artist), s(R.string.sort_album),
                s(R.string.sort_date), s(R.string.sort_duration)};
        final Sheet.Handle h = Sheet.open(this, s(R.string.sort_dialog));
        String cur = Prefs.sortOrder(this);
        for (int i = 0; i < keys.length; i++) {
            final String k = keys[i];
            TextView mark = Fmt.text(this, keys[i].equals(cur) ? "\u2713" : "", Fmt.T_BODY, Fmt.PRIMARY, true);
            LinearLayout row = Sheet.row(this, null, labels[i], null, mark);
            row.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    Prefs.setSortOrder(MainActivity.this, k);
                    h.dismiss();
                    refreshChips();
                    filter(search == null ? "" : search.getText().toString());
                }
            });
            h.add(row);
        }
        h.dialog.show();
    }

    private boolean hasRead() {
        if (Build.VERSION.SDK_INT >= 33) {
            return checkSelfPermission(Manifest.permission.READ_MEDIA_AUDIO) == PackageManager.PERMISSION_GRANTED;
        }
        return checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
    }

    private void requestIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33) {
            if (!hasRead()) requestPermissions(new String[]{Manifest.permission.READ_MEDIA_AUDIO}, 10);
        } else if (!hasRead()) {
            requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE}, 10);
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        if (code == 20) return;   // notifications refused or allowed: nothing else changes
        updatePermCard();
        if (hasRead()) load();
        else ErrorLog.add(this, s(R.string.screen_permissions), s(R.string.log_perm_refused));
    }

    private void updatePermCard() {
        if (permCard == null) return;
        if (hasRead()) {
            permCard.setVisibility(View.GONE);
            return;
        }
        permCard.setVisibility(View.VISIBLE);
        permTitle.setText(s(R.string.perm_title));
        permBody.setText(s(R.string.perm_body));
        permButton.setText(s(R.string.perm_button));
    }
}
