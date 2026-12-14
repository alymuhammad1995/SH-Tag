package com.aly.audiotagger;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Settings, one page per section. A player first and a tag editor second, so the sound and
 * playback sections come first and tags come sixth. Every row here changes something the app
 * actually reads; a row that only stored a value would not be on this screen.
 */
public class SettingsActivity extends Activity {

    private static final int SEC_SOUND = 0, SEC_PLAYBACK = 1, SEC_LIBRARY = 2,
            SEC_LOOK = 3, SEC_NOTIFY = 4, SEC_TAGS = 5, SEC_ABOUT = 6;

    private FrameLayout content;
    private int section = -1;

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
        FrameLayout shell = new FrameLayout(this);
        shell.setBackgroundColor(Fmt.BG);
        shell.setLayoutDirection(LocaleHelper.direction(this));
        content = new FrameLayout(this);
        shell.addView(content, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(shell);
        Fmt.edgeToEdge(this, shell);
        // A theme, accent, font or text-size change rebuilds the screen; it comes back on the
        // page he was on, not at the top of the list.
        int want = b == null ? -1 : b.getInt("section", -1);
        if (want >= 0) open(want);
        else showSections();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // The battery exemption is granted in a system screen, so the row is re-read on return.
        if (section == SEC_PLAYBACK) refresh();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("section", section);
    }

    @Override
    public void onBackPressed() {
        if (section >= 0) {
            showSections();
            return;
        }
        finish();
    }

    // ------------------------------------------------------------------ pages

    private void showSections() {
        section = -1;
        LinearLayout page = page(s(R.string.tab_settings), new View.OnClickListener() {
            public void onClick(View v) { finish(); }
        });
        LinearLayout card = card();
        card.addView(row(R.drawable.ic_speaker, s(R.string.sec_sound), null, SEC_SOUND, true));
        card.addView(row(R.drawable.ic_play_solid, s(R.string.sec_playback), null, SEC_PLAYBACK, true));
        card.addView(row(R.drawable.ic_tab_songs, s(R.string.tab_library), null, SEC_LIBRARY, true));
        card.addView(row(R.drawable.ic_theme, s(R.string.sec_look), null, SEC_LOOK, true));
        card.addView(row(R.drawable.ic_bell, s(R.string.sec_notify), null, SEC_NOTIFY, true));
        card.addView(row(R.drawable.ic_edit, s(R.string.sec_tags), null, SEC_TAGS, true));
        card.addView(row(R.drawable.ic_info, s(R.string.sec_about), null, SEC_ABOUT, true));
        bodyHolder.addView(card);
        content.removeAllViews();
        content.addView(frame(page));
    }

    private void open(int which) {
        section = which;
        LinearLayout page = null;
        switch (which) {
            case SEC_SOUND: page = soundPage(); break;
            case SEC_PLAYBACK: page = playbackPage(); break;
            case SEC_LIBRARY: page = libraryPage(); break;
            case SEC_LOOK: page = lookPage(); break;
            case SEC_NOTIFY: page = notifyPage(); break;
            case SEC_TAGS: page = tagsPage(); break;
            case SEC_ABOUT: page = aboutPage(); break;
            default: break;
        }
        if (page == null) return;
        content.removeAllViews();
        content.addView(frame(page));
    }

    private LinearLayout soundPage() {
        LinearLayout page = page(s(R.string.sec_sound), new View.OnClickListener() {
            public void onClick(View v) { showSections(); }
        });
        LinearLayout card = card();
        card.addView(row(R.drawable.ic_filter, s(R.string.row_equalizer),
                PlayerState.eqPreset < 0 ? s(R.string.eq_off) : "", 0, true, new View.OnClickListener() {
                    public void onClick(View v) { showEqualizer(); }
                }));
        card.addView(row(R.drawable.ic_speaker, s(R.string.bass_boost),
                PlayerState.bassBoost == 0 ? s(R.string.eq_off) : PlayerState.bassBoost / 10 + "%", 0, true,
                new View.OnClickListener() {
                    public void onClick(View v) { showBass(); }
                }));
        bodyHolder.addView(card);

        LinearLayout norm = card();
        norm.addView(toggle(s(R.string.row_replay_gain), s(R.string.replay_gain_hint), Prefs.replayGain(this),
                new IosSwitch.Listener() {
                    public void onChanged(boolean on) {
                        Prefs.setReplayGain(SettingsActivity.this, on);
                        PlaybackService.applyGainSetting(SettingsActivity.this);
                        refresh();
                    }
                }));
        bodyHolder.addView(norm);
        bodyHolder.addView(caption(s(R.string.replay_gain_note)));
        LinearLayout mode = card();
        mode.addView(row(R.drawable.ic_globe, s(R.string.replay_gain_mode),
                s(Prefs.replayGainMode(this) == 1 ? R.string.replay_gain_album : R.string.replay_gain_track),
                0, true, new View.OnClickListener() {
                    public void onClick(View v) {
                        Prefs.setReplayGainMode(SettingsActivity.this, Prefs.replayGainMode(SettingsActivity.this) == 0 ? 1 : 0);
                        PlaybackService.applyGainSetting(SettingsActivity.this);
                        refresh();
                    }
                }));
        bodyHolder.addView(mode);
        return page;
    }

    private LinearLayout playbackPage() {
        LinearLayout page = page(s(R.string.sec_playback), new View.OnClickListener() {
            public void onClick(View v) { showSections(); }
        });
        LinearLayout card = card();
        card.addView(row(R.drawable.ic_clock, s(R.string.sleep_timer), "", 0, true, new View.OnClickListener() {
            public void onClick(View v) { showSleep(); }
        }));
        card.addView(row(R.drawable.ic_play_solid, s(R.string.speed), PlayerState.speedPercent / 100f + "\u00d7", 0, true,
                new View.OnClickListener() {
                    public void onClick(View v) { showSpeed(); }
                }));
        bodyHolder.addView(card);

        LinearLayout toggles = card();
        toggles.addView(toggle(s(R.string.row_resume_last), s(R.string.resume_last_hint), Prefs.resumeLast(this),
                new IosSwitch.Listener() {
                    public void onChanged(boolean on) { Prefs.setResumeLast(SettingsActivity.this, on); }
                }));
        toggles.addView(toggle(s(R.string.row_headset), s(R.string.headset_hint), Prefs.headsetButtons(this),
                new IosSwitch.Listener() {
                    public void onChanged(boolean on) {
                        Prefs.setHeadsetButtons(SettingsActivity.this, on);
                        PlaybackService.applyHeadsetSetting(SettingsActivity.this);
                    }
                }));
        toggles.addView(row(R.drawable.ic_bell, s(R.string.row_battery), batteryState(), 0, true,
                new View.OnClickListener() {
                    public void onClick(View v) { askBattery(); }
                }));
        bodyHolder.addView(toggles);
        bodyHolder.addView(caption(s(R.string.battery_note)));
        return page;
    }

    private LinearLayout libraryPage() {
        LinearLayout page = page(s(R.string.tab_library), new View.OnClickListener() {
            public void onClick(View v) { showSections(); }
        });
        LinearLayout card = card();
        // The list re-reads covers on its next draw, which is exactly what this empties.
        card.addView(row(R.drawable.ic_circle, s(R.string.row_clear_covers), "", 0, false,
                new View.OnClickListener() {
                    public void onClick(View v) {
                        AudioRepo.COVER_CACHE_CLEAR();
                        android.widget.Toast.makeText(SettingsActivity.this, s(R.string.covers_cleared),
                                android.widget.Toast.LENGTH_SHORT).show();
                    }
                }));
        card.addView(row(R.drawable.ic_folder, s(R.string.row_scan_folders),
                getResources().getQuantityString(R.plurals.folder_count, Prefs.excludedDirs(this).size(), Prefs.excludedDirs(this).size()),
                0, true, new View.OnClickListener() {
                    public void onClick(View v) { showFolders(); }
                }));
        bodyHolder.addView(card);

        LinearLayout shortCard = card();
        shortCard.addView(toggle(s(R.string.row_short), getString(R.string.short_hint, Prefs.shortSeconds(this)),
                Prefs.skipShort(this), new IosSwitch.Listener() {
                    public void onChanged(boolean on) { Prefs.setSkipShort(SettingsActivity.this, on); }
                }));
        shortCard.addView(row(R.drawable.ic_clock, s(R.string.short_threshold),
                getString(R.string.seconds_value, Prefs.shortSeconds(this)), 0, true, new View.OnClickListener() {
                    public void onClick(View v) { showShortSteps(); }
                }));
        bodyHolder.addView(shortCard);

        LinearLayout sources = card();
        for (final String name : new String[]{"Deezer", "iTunes", "MusicBrainz"}) {
            sources.addView(toggle(s(R.string.cover_source) + " \u2022 " + name, null,
                    Prefs.coverSources(this).contains(name), new IosSwitch.Listener() {
                        public void onChanged(boolean on) {
                            Set<String> set = Prefs.coverSources(SettingsActivity.this);
                            if (on) set.add(name);
                            else if (set.size() > 1) set.remove(name);   // one source always stays
                            Prefs.setCoverSources(SettingsActivity.this, set);
                            refresh();
                        }
                    }));
        }
        bodyHolder.addView(sources);

        LinearLayout rules = card();
        rules.addView(toggle(s(R.string.row_skip_sounds), s(R.string.skip_sounds_hint), Prefs.skipSounds(this),
                new IosSwitch.Listener() {
                    public void onChanged(boolean on) { Prefs.setSkipSounds(SettingsActivity.this, on); }
                }));
        rules.addView(toggle(s(R.string.row_rec), s(R.string.rec_hint), Prefs.skipRecordings(this),
                new IosSwitch.Listener() {
                    public void onChanged(boolean on) { Prefs.setSkipRecordings(SettingsActivity.this, on); }
                }));
        rules.addView(toggle(s(R.string.row_min), getString(R.string.min_size_hint, Prefs.minSizeKb(this)),
                Prefs.minSizeOn(this), new IosSwitch.Listener() {
                    public void onChanged(boolean on) {
                        Prefs.setMinSizeOn(SettingsActivity.this, on);
                        refresh();
                    }
                }));
        rules.addView(row(R.drawable.ic_doc, s(R.string.row_min_size), getString(R.string.min_size_value, Prefs.minSizeKb(this)),
                0, true, new View.OnClickListener() {
                    public void onClick(View v) { showMinSize(); }
                }));
        rules.addView(row(R.drawable.ic_search, s(R.string.row_duplicates), "", 0, true,
                new View.OnClickListener() {
                    public void onClick(View v) {
                        try {
                            startActivity(new Intent(SettingsActivity.this, DuplicatesActivity.class));
                        } catch (Throwable ignored) {
                        }
                    }
                }));
        bodyHolder.addView(rules);

        LinearLayout listing = card();
        listing.addView(toggle(s(R.string.row_search), null, Prefs.showSearch(this), new IosSwitch.Listener() {
            public void onChanged(boolean on) { Prefs.setShowSearch(SettingsActivity.this, on); }
        }));
        listing.addView(toggle(s(R.string.row_remember_sort), s(R.string.remember_sort_hint), Prefs.rememberSort(this),
                new IosSwitch.Listener() {
                    public void onChanged(boolean on) { Prefs.setRememberSort(SettingsActivity.this, on); }
                }));
        bodyHolder.addView(listing);
        return page;
    }

    /** The smallest file the library keeps, in the steps a phone library actually needs. */
    private void showMinSize() {
        final Sheet.Handle h = Sheet.open(this, s(R.string.row_min_size));
        int[] steps = {100, 200, 300, 500, 1000};
        for (final int kb : steps) {
            TextView t = sheetRow(getString(R.string.min_size_value, kb), Prefs.minSizeKb(this) == kb);
            t.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    h.dismiss();
                    Prefs.setMinSizeKb(SettingsActivity.this, kb);
                    refresh();
                }
            });
            h.add(t);
        }
        h.dialog.show();
    }

    private LinearLayout lookPage() {
        LinearLayout page = page(s(R.string.sec_look), new View.OnClickListener() {
            public void onClick(View v) { showSections(); }
        });
        LinearLayout card = card();
        card.addView(row(R.drawable.ic_theme, s(R.string.row_theme), themeName(), 0, true, new View.OnClickListener() {
            public void onClick(View v) { pickTheme(); }
        }));
        card.addView(row(R.drawable.ic_circle, s(R.string.row_dark_style),
                s(Prefs.darkStyle(this) == 1 ? R.string.dark_style_pure : R.string.dark_style_soft), 0, true,
                new View.OnClickListener() {
                    public void onClick(View v) {
                        Prefs.setDarkStyle(SettingsActivity.this, Prefs.darkStyle(SettingsActivity.this) == 1 ? 0 : 1);
                        recreate();
                    }
                }));
        card.addView(row(R.drawable.ic_droplet, s(R.string.row_accent), accentName(), 0, true, new View.OnClickListener() {
            public void onClick(View v) { pickAccent(); }
        }));
        bodyHolder.addView(card);

        LinearLayout text = card();
        text.addView(row(R.drawable.ic_doc, s(R.string.row_text_size), Math.round(Prefs.textScale(this) * 100) + "%", 0, true,
                new View.OnClickListener() {
                    public void onClick(View v) { pickTextSize(); }
                }));
        text.addView(row(R.drawable.ic_edit, s(R.string.row_font), fontName(), 0, true,
                new View.OnClickListener() {
                    public void onClick(View v) { pickFont(); }
                }));
        bodyHolder.addView(text);
        return page;
    }

    private LinearLayout notifyPage() {
        LinearLayout page = page(s(R.string.sec_notify), new View.OnClickListener() {
            public void onClick(View v) { showSections(); }
        });
        LinearLayout card = card();
        card.addView(toggle(s(R.string.row_lock_screen), s(R.string.lock_screen_hint), Prefs.lockScreen(this),
                new IosSwitch.Listener() {
                    public void onChanged(boolean on) {
                        Prefs.setLockScreen(SettingsActivity.this, on);
                        PlaybackService.refreshNotification(SettingsActivity.this);
                    }
                }));
        bodyHolder.addView(card);
        bodyHolder.addView(caption(s(R.string.notify_note)));
        return page;
    }

    private LinearLayout tagsPage() {
        LinearLayout page = page(s(R.string.sec_tags), new View.OnClickListener() {
            public void onClick(View v) { showSections(); }
        });
        LinearLayout card = card();
        card.addView(toggle(s(R.string.row_backup), s(R.string.backup_hint), Prefs.backupBeforeSave(this),
                new IosSwitch.Listener() {
                    public void onChanged(boolean on) { Prefs.setBackupBeforeSave(SettingsActivity.this, on); }
                }));
        card.addView(row(R.drawable.ic_doc, s(R.string.row_editor_fields),
                getResources().getQuantityString(R.plurals.field_count, shownFields(), shownFields()), 0, true,
                new View.OnClickListener() {
                    public void onClick(View v) { pickFields(); }
                }));
        card.addView(row(R.drawable.ic_edit, s(R.string.row_rename_pattern), renameName(), 0, true,
                new View.OnClickListener() {
                    public void onClick(View v) { pickRename(); }
                }));
        bodyHolder.addView(card);
        return page;
    }

    private LinearLayout aboutPage() {
        LinearLayout page = page(s(R.string.sec_about), new View.OnClickListener() {
            public void onClick(View v) { showSections(); }
        });
        String version = "1.0";
        int code = 1;
        try {
            android.content.pm.PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
            if (pi.versionName != null) version = pi.versionName;
            code = pi.versionCode;
        } catch (Throwable ignored) {
        }
        LinearLayout card = card();
        card.addView(row(R.drawable.ic_info, s(R.string.row_installed),
                getString(R.string.installed_build_value, version, code, s(R.string.build_id)), 0, false, null));
        card.addView(row(R.drawable.ic_doc, s(R.string.row_backup_export), "", 0, true,
                new View.OnClickListener() {
                    public void onClick(View v) { exportBackup(); }
                }));
        card.addView(row(R.drawable.ic_folder, s(R.string.row_backup_import), "", 0, true,
                new View.OnClickListener() {
                    public void onClick(View v) { importBackup(); }
                }));
        card.addView(row(R.drawable.ic_clock, s(R.string.row_last_checked),
                Updates.relative(this, Prefs.lastChecked(this)), 0, false, null));
        card.addView(row(R.drawable.ic_globe, s(R.string.row_look_for_update), "", 0, true,
                new View.OnClickListener() {
                    public void onClick(View v) { checkUpdates(); }
                }));
        card.addView(toggle(s(R.string.row_tell_updates), s(R.string.updates_hint), Prefs.updatesOn(this),
                new IosSwitch.Listener() {
                    public void onChanged(boolean on) {
                        Prefs.setUpdatesOn(SettingsActivity.this, on);
                        UpdateScheduler.sync(SettingsActivity.this);
                        refresh();
                    }
                }));
        card.addView(row(R.drawable.ic_globe, "GitHub", Updates.RELEASES_PAGE, 0, true, new View.OnClickListener() {
            public void onClick(View v) {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(Updates.RELEASES_PAGE)));
                } catch (Throwable ignored) {
                }
            }
        }));
        card.addView(row(R.drawable.ic_doc, s(R.string.row_licences), "", 0, true, new View.OnClickListener() {
            public void onClick(View v) {
                final Sheet.Handle h = Sheet.open(SettingsActivity.this, s(R.string.row_licences));
                TextView body = Fmt.text(SettingsActivity.this, s(R.string.licences_body), Fmt.T_SUB, Fmt.TEXT, false);
                h.body.addView(body);
                h.body.addView(Sheet.action(SettingsActivity.this, s(R.string.done), true, new View.OnClickListener() {
                    public void onClick(View v) { h.dismiss(); }
                }));
                h.dialog.show();
            }
        }));
        bodyHolder.addView(card);
        return page;
    }

    /**
     * The same check the app does on open, run on demand and reported here rather than in a
     * dialog: the download itself happens in the browser, on the releases page.
     */
    private void checkUpdates() {
        final Sheet.Handle h = Sheet.open(this, s(R.string.row_look_for_update));
        final TextView status = Fmt.text(this, s(R.string.update_checking), Fmt.T_SUB, Fmt.MUTED, false);
        status.setPadding(0, Fmt.dp(this, 6), 0, Fmt.dp(this, 6));
        h.body.addView(status);
        h.body.addView(Sheet.action(this, s(R.string.done), true, new View.OnClickListener() {
            public void onClick(View v) { h.dismiss(); }
        }));
        h.dialog.show();
        Updates.check(this, new Updates.Callback() {
            public void done(final String tag) {
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (isFinishing()) return;
                        if (tag == null) {
                            status.setText(s(R.string.update_check_failed));
                            return;
                        }
                        String installed = "";
                        try {
                            android.content.pm.PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
                            installed = pi.versionName == null ? "" : pi.versionName;
                        } catch (Throwable ignored) {
                        }
                        if (Updates.isNewer(tag, installed)) {
                            status.setTextColor(Fmt.PRIMARY);
                            status.setText(getString(R.string.update_available_body, tag));
                        } else {
                            status.setTextColor(Fmt.MUTED);
                            status.setText(getString(R.string.update_latest, installed));
                        }
                    }
                });
            }
        });
    }

    // ------------------------------------------------------------------ sheets

    private void showEqualizer() {
        final Sheet.Handle h = Sheet.open(this, s(R.string.row_equalizer));
        TextView off = sheetRow(s(R.string.eq_off), PlayerState.eqPreset < 0);
        off.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                h.dismiss();
                PlaybackService.send(SettingsActivity.this, PlaybackService.CMD_EQ, -1);
                refresh();
            }
        });
        h.add(off);
        List<String> presets = PlaybackService.equalizerPresets(this);
        if (presets.isEmpty()) {
            TextView none = Fmt.text(this, s(R.string.eq_unavailable), Fmt.T_FOOT, Fmt.MUTED, false);
            none.setPadding(0, Fmt.dp(this, 10), 0, Fmt.dp(this, 10));
            h.add(none);
        }
        for (int i = 0; i < presets.size(); i++) {
            final int at = i;
            TextView t = sheetRow(presets.get(i), PlayerState.eqPreset == i);
            t.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    h.dismiss();
                    PlaybackService.send(SettingsActivity.this, PlaybackService.CMD_EQ, at);
                    refresh();
                }
            });
            h.add(t);
        }
        h.dialog.show();
    }

    private void showBass() {
        final Sheet.Handle h = Sheet.open(this, s(R.string.bass_boost));
        final int[] steps = {0, 400, 800};
        for (int i = 0; i < steps.length; i++) {
            final int value = steps[i];
            TextView t = sheetRow(i == 0 ? s(R.string.eq_off) : (i * 50) + "%", PlayerState.bassBoost == value);
            t.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    h.dismiss();
                    PlaybackService.send(SettingsActivity.this, PlaybackService.CMD_BASS, value);
                    refresh();
                }
            });
            h.add(t);
        }
        h.dialog.show();
    }

    // ------------------------------------------------------------------ backup

    private static final int REQ_BACKUP_OUT = 71, REQ_BACKUP_IN = 72;

    /** One file he chooses the place of; the sheet afterwards says exactly where it went. */
    private void exportBackup() {
        try {
            Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("application/json");
            String day = new java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(new java.util.Date());
            i.putExtra(Intent.EXTRA_TITLE, "sh-tag-backup-" + day + ".json");
            startActivityForResult(i, REQ_BACKUP_OUT);
        } catch (Throwable t) {
            android.widget.Toast.makeText(this, s(R.string.backup_failed), android.widget.Toast.LENGTH_LONG).show();
        }
    }

    private void importBackup() {
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            startActivityForResult(i, REQ_BACKUP_IN);
        } catch (Throwable t) {
            android.widget.Toast.makeText(this, s(R.string.backup_failed), android.widget.Toast.LENGTH_LONG).show();
        }
    }

    private void writeBackup(final Uri uri) {
        new Thread(new Runnable() {
            public void run() {
                String err = null;
                try {
                    java.io.OutputStream out = getContentResolver().openOutputStream(uri);
                    if (out == null) throw new Exception("no stream");
                    try {
                        out.write(BackupData.export(SettingsActivity.this).toString(2).getBytes("UTF-8"));
                    } finally {
                        out.close();
                    }
                } catch (Throwable t) {
                    err = String.valueOf(t.getMessage());
                }
                final String ferr = err;
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (ferr != null) {
                            Sheet.message(SettingsActivity.this, s(R.string.row_backup_export), ferr);
                            return;
                        }
                        final Sheet.Handle h = Sheet.open(SettingsActivity.this, s(R.string.row_backup_export));
                        TextView ok = Fmt.text(SettingsActivity.this, s(R.string.backup_saved), Fmt.T_SUB, Fmt.TEXT, false);
                        h.body.addView(ok);
                        TextView where = Fmt.text(SettingsActivity.this, uri.toString(), Fmt.T_FOOT, Fmt.MUTED, false);
                        where.setPadding(0, Fmt.dp(SettingsActivity.this, 8), 0, Fmt.dp(SettingsActivity.this, 8));
                        h.body.addView(where);
                        h.body.addView(Sheet.action(SettingsActivity.this, s(R.string.done), true,
                                new View.OnClickListener() {
                                    public void onClick(View v) { h.dismiss(); }
                                }));
                        h.dialog.show();
                    }
                });
            }
        }).start();
    }

    private void readBackup(final Uri uri) {
        new Thread(new Runnable() {
            public void run() {
                String err = null;
                int restored = 0;
                try {
                    java.io.InputStream in = getContentResolver().openInputStream(uri);
                    if (in == null) throw new Exception("no stream");
                    java.io.ByteArrayOutputStream buf = new java.io.ByteArrayOutputStream();
                    byte[] b = new byte[8192];
                    int n;
                    while ((n = in.read(b)) > 0) buf.write(b, 0, n);
                    in.close();
                    restored = BackupData.importInto(SettingsActivity.this, new String(buf.toByteArray(), "UTF-8"));
                } catch (Throwable t) {
                    err = String.valueOf(t.getMessage());
                }
                final String ferr = err;
                final int count = restored;
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (ferr != null) {
                            Sheet.message(SettingsActivity.this, s(R.string.row_backup_import), ferr);
                            return;
                        }
                        final Sheet.Handle h = Sheet.open(SettingsActivity.this, s(R.string.row_backup_import));
                        TextView ok = Fmt.text(SettingsActivity.this, getString(R.string.backup_restored, count),
                                Fmt.T_SUB, Fmt.TEXT, false);
                        h.body.addView(ok);
                        h.body.addView(Sheet.action(SettingsActivity.this, s(R.string.done), true,
                                new View.OnClickListener() {
                                    public void onClick(View v) {
                                        h.dismiss();
                                        recreate();
                                    }
                                }));
                        h.dialog.show();
                    }
                });
            }
        }).start();
    }

    /** Whether Android has been told not to freeze this app when the screen goes off. */
    private boolean batteryExempt() {
        try {
            android.os.PowerManager pm = (android.os.PowerManager) getSystemService(POWER_SERVICE);
            return pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
        } catch (Throwable t) {
            return false;
        }
    }

    private String batteryState() {
        return s(batteryExempt() ? R.string.battery_on : R.string.battery_off);
    }

    /**
     * The system dialog that takes this app off the battery-optimisation list. If the ROM does
     * not offer it, the list itself is opened rather than pretending something happened.
     */
    private void askBattery() {
        if (batteryExempt()) {
            try {
                startActivity(new Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            } catch (Throwable ignored) {
            }
            return;
        }
        try {
            Intent i = new Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
            i.setData(Uri.parse("package:" + getPackageName()));
            startActivity(i);
            return;
        } catch (Throwable ignored) {
        }
        try {
            startActivity(new Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
        } catch (Throwable t) {
            android.widget.Toast.makeText(this, s(R.string.battery_manual), android.widget.Toast.LENGTH_LONG).show();
        }
    }

    private void showSleep() {
        final Sheet.Handle h = Sheet.open(this, s(R.string.sleep_timer));
        int[] minutes = {5, 10, 15, 30, 60};
        for (final int m : minutes) {
            TextView t = sheetRow(getResources().getQuantityString(R.plurals.minutes, m, m), false);
            t.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    h.dismiss();
                    if (PlaybackService.current != null) {
                        PlaybackService.current.setSleepTimer(m);
                        android.widget.Toast.makeText(SettingsActivity.this, getString(R.string.sleep_set, m),
                                android.widget.Toast.LENGTH_SHORT).show();
                    }
                }
            });
            h.add(t);
        }
        TextView off = sheetRow(s(R.string.sleep_off), false);
        off.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                h.dismiss();
                if (PlaybackService.current != null) PlaybackService.current.setSleepTimer(0);
            }
        });
        h.add(off);
        h.dialog.show();
    }

    private void showSpeed() {
        final Sheet.Handle h = Sheet.open(this, s(R.string.speed));
        int[] speeds = {75, 100, 125, 150, 200};
        for (final int pct : speeds) {
            TextView t = sheetRow((pct / 100f) + "\u00d7", pct == PlayerState.speedPercent);
            t.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    h.dismiss();
                    PlaybackService.send(SettingsActivity.this, PlaybackService.CMD_SPEED, pct);
                    refresh();
                }
            });
            h.add(t);
        }
        h.dialog.show();
    }

    private void showFolders() {
        final Sheet.Handle h = Sheet.open(this, s(R.string.row_scan_folders));
        final Set<String> dirs = Prefs.excludedDirs(this);
        if (dirs.isEmpty()) {
            TextView none = Fmt.text(this, s(R.string.nothing_excluded), Fmt.T_FOOT, Fmt.MUTED, false);
            none.setPadding(0, Fmt.dp(this, 10), 0, Fmt.dp(this, 10));
            h.add(none);
        }
        for (final String d : new ArrayList<String>(dirs)) {
            TextView t = sheetRow(d + "   \u2715", false);
            t.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    Set<String> set = Prefs.excludedDirs(SettingsActivity.this);
                    set.remove(d);
                    Prefs.setExcludedDirs(SettingsActivity.this, set);
                    h.dismiss();
                    refresh();
                }
            });
            h.add(t);
        }
        TextView add = Fmt.text(this, s(R.string.row_folders), Fmt.T_SUB, Fmt.PRIMARY, true);
        add.setPadding(0, Fmt.dp(this, 14), 0, Fmt.dp(this, 14));
        add.setMinimumHeight(Fmt.dp(this, 48));
        add.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                h.dismiss();
                try {
                    startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), 61);
                } catch (Throwable ignored) {
                }
            }
        });
        Fmt.pressable(add);
        h.add(add);
        h.dialog.show();
    }

    private void showShortSteps() {
        final Sheet.Handle h = Sheet.open(this, s(R.string.short_threshold));
        int[] values = {15, 30, 45, 60, 90, 120};
        for (final int v : values) {
            TextView t = sheetRow(getString(R.string.seconds_value, v), Prefs.shortSeconds(this) == v);
            t.setOnClickListener(new View.OnClickListener() {
                public void onClick(View view) {
                    h.dismiss();
                    Prefs.setShortSeconds(SettingsActivity.this, v);
                    refresh();
                }
            });
            h.add(t);
        }
        h.dialog.show();
    }

    private void pickTheme() {
        final Sheet.Handle h = Sheet.open(this, s(R.string.row_theme));
        String[] names = {s(R.string.theme_system), s(R.string.theme_light), s(R.string.theme_dark)};
        for (int i = 0; i < names.length; i++) {
            final int mode = i;
            TextView t = sheetRow(names[i], Prefs.themeMode(this) == mode);
            t.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    h.dismiss();
                    Prefs.setThemeMode(SettingsActivity.this, mode);
                    recreate();
                }
            });
            h.add(t);
        }
        h.dialog.show();
    }

    private void pickAccent() {
        final Sheet.Handle h = Sheet.open(this, s(R.string.row_accent));
        String[] names = {s(R.string.accent_blue), s(R.string.accent_green), s(R.string.accent_orange), s(R.string.accent_purple)};
        for (int i = 0; i < names.length; i++) {
            final int which = i;
            TextView t = sheetRow(names[i], Prefs.accent(this) == which);
            t.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    h.dismiss();
                    Prefs.setAccent(SettingsActivity.this, which);
                    recreate();
                }
            });
            h.add(t);
        }
        h.dialog.show();
    }

    private void pickTextSize() {
        final Sheet.Handle h = Sheet.open(this, s(R.string.row_text_size));
        int[] values = {85, 100, 115, 130};
        for (final int v : values) {
            TextView t = sheetRow(v + "%", Math.round(Prefs.textScale(this) * 100) == v);
            t.setOnClickListener(new View.OnClickListener() {
                public void onClick(View view) {
                    h.dismiss();
                    Prefs.setTextScale(SettingsActivity.this, v);
                    recreate();
                }
            });
            h.add(t);
        }
        h.dialog.show();
    }

    private static final String[] FIELD_KEYS = {"title", "artist", "album", "albumArtist", "year",
            "genre", "track", "comment", "bpm", "disc"};

    private int shownFields() {
        Set<String> set = Prefs.editorFields(this);
        return set.isEmpty() ? FIELD_KEYS.length : set.size();
    }

    private void pickFields() {
        Set<String> current = Prefs.editorFields(this);
        final Set<String> chosen = current.isEmpty()
                ? new LinkedHashSet<String>(java.util.Arrays.asList(FIELD_KEYS))
                : new LinkedHashSet<String>(current);
        final Sheet.Handle h = Sheet.open(this, s(R.string.row_editor_fields));
        String[] names = {s(R.string.field_title), s(R.string.field_artist), s(R.string.field_album),
                s(R.string.field_album_artist), s(R.string.field_year), s(R.string.field_genre),
                s(R.string.field_track), s(R.string.field_comment), s(R.string.field_bpm), s(R.string.field_disc)};
        for (int i = 0; i < FIELD_KEYS.length; i++) {
            final String key = FIELD_KEYS[i];
            final TextView t = sheetRow(names[i] + (chosen.contains(key) ? "   \u2713" : ""), false);
            t.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    if (chosen.contains(key)) {
                        if (chosen.size() == 1) return;   // never leave the form with nothing
                        chosen.remove(key);
                    } else {
                        chosen.add(key);
                    }
                    Prefs.setEditorFields(SettingsActivity.this, chosen);
                    h.dismiss();
                    pickFields();
                }
            });
            h.add(t);
        }
        TextView done = Fmt.text(this, s(R.string.done), Fmt.T_SUB, Fmt.PRIMARY, true);
        done.setGravity(Gravity.CENTER);
        done.setPadding(0, Fmt.dp(this, 14), 0, Fmt.dp(this, 14));
        done.setMinimumHeight(Fmt.dp(this, 48));
        done.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                h.dismiss();
                refresh();
            }
        });
        Fmt.pressable(done);
        h.add(done);
        h.dialog.show();
    }

    private String renameName() {
        switch (Prefs.renamePattern(this)) {
            case 1: return s(R.string.pattern_title);
            case 2: return s(R.string.pattern_track);
            case 3: return s(R.string.pattern_album);
            default: return s(R.string.pattern_artist_title);
        }
    }

    private void pickRename() {
        final Sheet.Handle h = Sheet.open(this, s(R.string.row_rename_pattern));
        int[] labels = {R.string.pattern_artist_title, R.string.pattern_title, R.string.pattern_track, R.string.pattern_album};
        for (int i = 0; i < labels.length; i++) {
            final int which = i;
            TextView t = sheetRow(s(labels[i]), Prefs.renamePattern(this) == which);
            t.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    h.dismiss();
                    Prefs.setRenamePattern(SettingsActivity.this, which);
                    refresh();
                }
            });
            h.add(t);
        }
        h.dialog.show();
    }

    private String themeName() {
        int mode = Prefs.themeMode(this);
        return s(mode == 1 ? R.string.theme_light : mode == 2 ? R.string.theme_dark : R.string.theme_system);
    }

    private String fontName() {
        int i = Prefs.fontPair(this);
        return s(i == 1 ? R.string.pair_2 : i == 2 ? R.string.pair_3 : i == 3 ? R.string.pair_4 : R.string.pair_1);
    }

    /** The face pair is read when each view is made, so the page is rebuilt with it. */
    private void pickFont() {
        final Sheet.Handle h = Sheet.open(this, s(R.string.row_font));
        int[] names = {R.string.pair_1, R.string.pair_2, R.string.pair_3, R.string.pair_4};
        for (int i = 0; i < names.length; i++) {
            final int which = i;
            TextView t = sheetRow(s(names[i]), Prefs.fontPair(this) == i);
            t.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    h.dismiss();
                    Prefs.setFontPair(SettingsActivity.this, which);
                    recreate();
                }
            });
            h.add(t);
        }
        h.dialog.show();
    }

    private String accentName() {
        int i = Prefs.accent(this);
        return s(i == 1 ? R.string.accent_green : i == 2 ? R.string.accent_orange
                : i == 3 ? R.string.accent_purple : R.string.accent_blue);
    }

    private void refresh() {
        if (section >= 0) open(section);
        else showSections();
    }

    // ------------------------------------------------------------------ pieces

    private LinearLayout page(String title, View.OnClickListener back) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Fmt.BG);
        root.setLayoutDirection(LocaleHelper.direction(this));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Fmt.dp(this, 12), Fmt.dp(this, 6), Fmt.dp(this, 12), Fmt.dp(this, 6));
        android.widget.ImageView b = new android.widget.ImageView(this);
        b.setImageResource(LocaleHelper.isRtl(this) ? R.drawable.ic_chevron_right : R.drawable.ic_chevron_left);
        b.setColorFilter(Fmt.PRIMARY);
        b.setPadding(Fmt.dp(this, 12), Fmt.dp(this, 12), Fmt.dp(this, 12), Fmt.dp(this, 12));
        b.setOnClickListener(back);
        Fmt.pressable(b);
        bar.addView(b, new LinearLayout.LayoutParams(Fmt.dp(this, 48), Fmt.dp(this, 48)));
        TextView t = Fmt.text(this, title, 20, Fmt.TEXT, true);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tp.setMarginStart(Fmt.dp(this, 6));
        bar.addView(t, tp);
        root.addView(bar);

        ScrollView sc = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(Fmt.dp(this, 16), Fmt.dp(this, 6), Fmt.dp(this, 16), Fmt.dp(this, 28));
        sc.addView(body);
        root.addView(sc, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        bodyHolder = body;
        return root;
    }

    private LinearLayout bodyHolder;

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(Fmt.round(Fmt.CARD, 14, this));
        c.setPadding(Fmt.dp(this, 14), Fmt.dp(this, 4), Fmt.dp(this, 14), Fmt.dp(this, 4));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = Fmt.dp(this, 12);
        c.setLayoutParams(p);
        return c;
    }

    private TextView caption(String text) {
        TextView t = Fmt.text(this, text, Fmt.T_FOOT, Fmt.MUTED, false);
        t.setPadding(Fmt.dp(this, 4), Fmt.dp(this, 8), Fmt.dp(this, 4), 0);
        return t;
    }

    private LinearLayout row(int iconRes, String title, String value, int sectionIndex, boolean chevron) {
        return row(iconRes, title, value, sectionIndex, chevron, null);
    }

    private LinearLayout row(int iconRes, String title, String value, int sectionIndex, boolean chevron,
                             final View.OnClickListener click) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(Fmt.dp(this, 52));
        r.setPadding(0, Fmt.dp(this, 6), 0, Fmt.dp(this, 6));
        android.widget.ImageView icon = new android.widget.ImageView(this);
        icon.setImageResource(iconRes);
        icon.setColorFilter(Fmt.MUTED);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(Fmt.dp(this, 22), Fmt.dp(this, 22));
        ilp.setMarginEnd(Fmt.dp(this, 14));
        r.addView(icon, ilp);
        TextView t = Fmt.text(this, title, 16, Fmt.TEXT, false);
        r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (value != null && value.length() > 0) {
            TextView v = Fmt.text(this, value, 13, Fmt.MUTED, false);
            v.setMaxLines(1);
            v.setEllipsize(android.text.TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams vp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            vp.setMarginStart(Fmt.dp(this, 10));
            r.addView(v, vp);
        }
        if (chevron) {
            android.widget.ImageView c = new android.widget.ImageView(this);
            c.setImageResource(LocaleHelper.isRtl(this) ? R.drawable.ic_chevron_left : R.drawable.ic_chevron_right);
            c.setColorFilter(Fmt.MUTED);
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(Fmt.dp(this, 18), Fmt.dp(this, 18));
            cp.setMarginStart(Fmt.dp(this, 8));
            r.addView(c, cp);
        }
        final int target = sectionIndex;
        r.setOnClickListener(click != null ? click : new View.OnClickListener() {
            public void onClick(View v) { open(target); }
        });
        Fmt.pressable(r);
        return r;
    }

    private LinearLayout toggle(String title, String support, boolean on, IosSwitch.Listener listener) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(Fmt.dp(this, 52));
        r.setPadding(0, Fmt.dp(this, 6), 0, Fmt.dp(this, 6));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView t = Fmt.text(this, title, 16, Fmt.TEXT, false);
        col.addView(t);
        if (support != null && support.length() > 0) {
            TextView sup = Fmt.text(this, support, 12, Fmt.MUTED, false);
            sup.setPadding(0, Fmt.dp(this, 2), 0, 0);
            col.addView(sup);
        }
        r.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        IosSwitch sw = new IosSwitch(this, on);
        sw.setListener(listener);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.setMarginStart(Fmt.dp(this, 12));
        r.addView(sw, sp);
        return r;
    }

    private TextView sheetRow(String label, boolean selected) {
        TextView t = Fmt.text(this, label, Fmt.T_SUB, selected ? Fmt.PRIMARY : Fmt.TEXT, selected);
        t.setPadding(0, Fmt.dp(this, 14), 0, Fmt.dp(this, 14));
        t.setMinimumHeight(Fmt.dp(this, 48));
        Fmt.pressable(t);
        return t;
    }

    private View frame(View page) {
        FrameLayout f = new FrameLayout(this);
        f.addView(page, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return f;
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_BACKUP_OUT && res == RESULT_OK && data != null && data.getData() != null) {
            writeBackup(data.getData());
            return;
        }
        if (req == REQ_BACKUP_IN && res == RESULT_OK && data != null && data.getData() != null) {
            readBackup(data.getData());
            return;
        }
        if (req == 61 && res == RESULT_OK && data != null && data.getData() != null) {
            // Keep the grant: the folder he picked has to still be readable after a restart.
            try {
                getContentResolver().takePersistableUriPermission(data.getData(),
                        Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Throwable ignored) {
            }
            String path = pathFromTreeUri(data.getData());
            if (path == null) {
                android.widget.Toast.makeText(this, s(R.string.folder_path_failed), android.widget.Toast.LENGTH_LONG).show();
                return;
            }
            Set<String> set = Prefs.excludedDirs(this);
            set.add(path);
            Prefs.setExcludedDirs(this, set);
            refresh();
        }
    }

    /** primary:Music/Recordings -> /storage/emulated/0/Music/Recordings */
    private String pathFromTreeUri(Uri uri) {
        try {
            String docId = android.provider.DocumentsContract.getTreeDocumentId(uri);
            if (docId == null) return null;
            int colon = docId.indexOf(':');
            if (colon < 0) return null;
            String vol = docId.substring(0, colon);
            String rest = docId.substring(colon + 1);
            String root = "primary".equals(vol) ? "/storage/emulated/0" : "/storage/" + vol;
            return rest.length() == 0 ? root : root + "/" + rest;
        } catch (Throwable t) {
            return null;
        }
    }
}
