package com.aly.audiotagger;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Bundle;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.aly.audiotagger.core.Change;
import com.aly.audiotagger.core.TagData;
import com.aly.audiotagger.core.TagEngine;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

public class EditorActivity extends Activity {

    private String path;
    private EditText fTitle, fArtist, fAlbum, fAlbumArtist, fYear, fGenre, fTrack;
    private ImageView cover;
    private TextView coverHint, status, meta;
    private Button saveBtn, undoBtn, coverBtn, removeCoverBtn;
    private byte[] newCover;
    private String newCoverMime;
    private boolean removeCover;
    private byte[] shownCover;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private boolean busy;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        path = getIntent().getStringExtra("path");
        TagEngine.useAndroidImages(true);
        getWindow().setStatusBarColor(Fmt.PRIMARY_DARK);
        setContentView(buildUi());
        load();
    }

    @Override
    protected void onDestroy() {
        io.shutdownNow();
        super.onDestroy();
    }

    private View buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Fmt.BG);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(Fmt.PRIMARY);
        int p = Fmt.dp(this, 18);
        bar.setPadding(p, Fmt.dp(this, 16), p, Fmt.dp(this, 16));
        TextView back = Fmt.text(this, "‹ رجوع", 16, 0xFFFFFFFF, true);
        back.setPadding(0, Fmt.dp(this, 4), Fmt.dp(this, 12), Fmt.dp(this, 4));
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { finish(); }
        });
        bar.addView(back);
        TextView t = Fmt.text(this, "تعديل الأغنية", 18, 0xFFFFFFFF, true);
        bar.addView(t);
        root.addView(bar);

        ScrollView sc = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(p, Fmt.dp(this, 14), p, Fmt.dp(this, 24));
        sc.addView(body);

        // cover card
        LinearLayout coverCard = new LinearLayout(this);
        coverCard.setOrientation(LinearLayout.VERTICAL);
        coverCard.setGravity(Gravity.CENTER_HORIZONTAL);
        coverCard.setBackground(Fmt.round(Fmt.CARD, 16, this));
        coverCard.setPadding(Fmt.dp(this, 16), Fmt.dp(this, 16), Fmt.dp(this, 16), Fmt.dp(this, 16));

        cover = new ImageView(this);
        cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        cover.setBackground(Fmt.round(0xFFEDF0EF, 12, this));
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(Fmt.dp(this, 150), Fmt.dp(this, 150));
        coverCard.addView(cover, cp);

        coverHint = Fmt.text(this, "مفيش صورة", 12, Fmt.MUTED, false);
        coverHint.setPadding(0, Fmt.dp(this, 8), 0, 0);
        coverCard.addView(coverHint);

        LinearLayout coverRow = new LinearLayout(this);
        coverRow.setOrientation(LinearLayout.HORIZONTAL);
        coverRow.setGravity(Gravity.CENTER);
        coverBtn = smallButton("تغيير الصورة", true);
        coverBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { pickImage(); }
        });
        removeCoverBtn = smallButton("إزالة", false);
        removeCoverBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                newCover = null;
                removeCover = true;
                shownCover = null;
                cover.setImageDrawable(null);
                cover.setBackground(Fmt.round(0xFFEDF0EF, 12, EditorActivity.this));
                coverHint.setText("هيتشال عند الحفظ");
            }
        });
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.leftMargin = Fmt.dp(this, 8);
        bp.rightMargin = Fmt.dp(this, 8);
        bp.topMargin = Fmt.dp(this, 10);
        coverRow.addView(coverBtn, bp);
        coverRow.addView(removeCoverBtn, bp);
        coverCard.addView(coverRow);
        body.addView(coverCard);

        meta = Fmt.text(this, "", 12, Fmt.MUTED, false);
        meta.setPadding(Fmt.dp(this, 4), Fmt.dp(this, 10), Fmt.dp(this, 4), Fmt.dp(this, 6));
        body.addView(meta);

        // fields
        LinearLayout fields = new LinearLayout(this);
        fields.setOrientation(LinearLayout.VERTICAL);
        fields.setBackground(Fmt.round(Fmt.CARD, 16, this));
        fields.setPadding(Fmt.dp(this, 16), Fmt.dp(this, 8), Fmt.dp(this, 16), Fmt.dp(this, 12));
        fTitle = addField(fields, "اسم الأغنية");
        fArtist = addField(fields, "الفنان");
        fAlbum = addField(fields, "الألبوم");
        fAlbumArtist = addField(fields, "فنان الألبوم");
        LinearLayout duo = new LinearLayout(this);
        duo.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout c1 = new LinearLayout(this);
        c1.setOrientation(LinearLayout.VERTICAL);
        LinearLayout c2 = new LinearLayout(this);
        c2.setOrientation(LinearLayout.VERTICAL);
        fYear = addField(c1, "السنة");
        fGenre = addField(c2, "النوع");
        LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        duo.addView(c1, half);
        LinearLayout.LayoutParams half2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        half2.rightMargin = Fmt.dp(this, 10);
        duo.addView(c2, half2);
        fields.addView(duo);
        LinearLayout c3 = new LinearLayout(this);
        c3.setOrientation(LinearLayout.VERTICAL);
        fTrack = addField(c3, "رقم التراك");
        fields.addView(c3);
        body.addView(fields);

        status = Fmt.text(this, "", 13, Fmt.MUTED, false);
        status.setPadding(Fmt.dp(this, 4), Fmt.dp(this, 12), Fmt.dp(this, 4), Fmt.dp(this, 6));
        body.addView(status);

        saveBtn = new Button(this);
        saveBtn.setAllCaps(false);
        saveBtn.setTextSize(16);
        saveBtn.setText("حفظ في الملف");
        saveBtn.setTextColor(0xFFFFFFFF);
        saveBtn.setBackground(Fmt.round(Fmt.PRIMARY, 14, this));
        saveBtn.setPadding(0, Fmt.dp(this, 12), 0, Fmt.dp(this, 12));
        saveBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { save(); }
        });
        body.addView(saveBtn);

        undoBtn = new Button(this);
        undoBtn.setAllCaps(false);
        undoBtn.setTextSize(14);
        undoBtn.setText("تراجع عن آخر حفظ");
        undoBtn.setTextColor(Fmt.PRIMARY);
        undoBtn.setBackground(Fmt.roundStroke(Fmt.CARD, 14, Fmt.LINE, 1, this));
        undoBtn.setPadding(0, Fmt.dp(this, 10), 0, Fmt.dp(this, 10));
        undoBtn.setVisibility(View.GONE);
        undoBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { undo(); }
        });
        LinearLayout.LayoutParams up = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        up.topMargin = Fmt.dp(this, 10);
        body.addView(undoBtn, up);

        root.addView(sc, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        // Keep the keyboard away until he taps a field.
        root.setFocusableInTouchMode(true);
        root.requestFocus();
        return root;
    }

    private Button smallButton(String label, boolean primary) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(label);
        b.setTextSize(13);
        b.setPadding(Fmt.dp(this, 16), Fmt.dp(this, 6), Fmt.dp(this, 16), Fmt.dp(this, 6));
        if (primary) {
            b.setTextColor(0xFFFFFFFF);
            b.setBackground(Fmt.round(Fmt.PRIMARY, 10, this));
        } else {
            b.setTextColor(Fmt.MUTED);
            b.setBackground(Fmt.roundStroke(0xFFF2F4F3, 10, Fmt.LINE, 1, this));
        }
        return b;
    }

    private EditText addField(LinearLayout parent, String label) {
        TextView l = Fmt.text(this, label, 12, Fmt.MUTED, false);
        l.setPadding(Fmt.dp(this, 2), Fmt.dp(this, 10), Fmt.dp(this, 2), 0);
        parent.addView(l);
        EditText e = new EditText(this);
        e.setTextSize(16);
        e.setTextColor(Fmt.TEXT);
        e.setSingleLine(true);
        e.setBackground(Fmt.roundStroke(0xFFF7F8F8, 10, Fmt.LINE, 1, this));
        e.setPadding(Fmt.dp(this, 12), Fmt.dp(this, 8), Fmt.dp(this, 12), Fmt.dp(this, 8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Fmt.dp(this, 4);
        parent.addView(e, lp);
        return e;
    }

    // ------------------------------------------------------------- data

    private void load() {
        setBusy(true, "بيقرا بيانات الملف...");
        io.execute(new Runnable() {
            public void run() {
                String err = null;
                TagData d = null;
                byte[] cov = null;
                try {
                    File f = new File(path);
                    d = TagEngine.read(f);
                    cov = TagEngine.readCover(f);
                } catch (Throwable t) {
                    err = String.valueOf(t.getMessage());
                }
                final TagData fd = d;
                final byte[] fcov = cov;
                final String ferr = err;
                runOnUiThread(new Runnable() {
                    public void run() {
                        setBusy(false, "");
                        if (fd == null) {
                            status.setText("مش قادر أقرا الملف: " + ferr);
                            saveBtn.setEnabled(false);
                            return;
                        }
                        fTitle.setText(fd.title);
                        fArtist.setText(fd.artist);
                        fAlbum.setText(fd.album);
                        fAlbumArtist.setText(fd.albumArtist);
                        fYear.setText(fd.year);
                        fGenre.setText(fd.genre);
                        fTrack.setText(fd.track);
                        shownCover = fcov;
                        showCover(fcov);
                        long kb = new File(path).length() / 1024;
                        meta.setText(fd.format + " • " + (fd.durationMs / 1000) + " ثانية • " + kb + " كيلوبايت");
                        status.setText("التعديل بيتكتب جوّه الملف، والنظام بيحدّث قاعدته بعد الحفظ.");
                        refreshUndo();
                    }
                });
            }
        });
    }

    private void showCover(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            cover.setImageDrawable(null);
            cover.setBackground(Fmt.round(0xFFEDF0EF, 12, this));
            coverHint.setText("مفيش صورة");
            return;
        }
        Bitmap bm = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
        if (bm == null) {
            coverHint.setText("فيها صورة بس مش قادر أعرضها");
            return;
        }
        cover.setBackground(null);
        cover.setImageBitmap(bm);
        coverHint.setText("صورة مدمجة " + bm.getWidth() + "×" + bm.getHeight());
    }

    private void pickImage() {
        try {
            Intent i = new Intent(Intent.ACTION_GET_CONTENT);
            i.setType("image/*");
            i.addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(i, 21);
        } catch (Throwable t) {
            Toast.makeText(this, "مفيش تطبيق صور متاح", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_WRITE) {
            if (res == RESULT_OK) {
                runAction(pendingAction, pendingAction == 1 ? "بيحفظ في الملف..." : "بيرجّع النسخة الأصلية...");
            } else {
                status.setText("النظام ماسمحش بالتعديل على الملف ده.");
                new AlertDialog.Builder(this)
                        .setTitle("مفيش إذن تعديل")
                        .setMessage("من غير إذن الكتابة في الملف ده مش هينفع أعدّله. جرّب تاني ووافق على الرسالة اللي بتظهر.")
                        .setPositiveButton("تمام", null).show();
            }
            return;
        }
        if (req == 21 && res == RESULT_OK && data != null && data.getData() != null) {
            try {
                byte[] b = shrink(readAll(data.getData()));
                if (b == null || b.length == 0) {
                    Toast.makeText(this, "مش قادر أقرا الصورة", Toast.LENGTH_SHORT).show();
                    return;
                }
                newCover = b;
                newCoverMime = TagEngine.mimeOf(b);
                removeCover = false;
                shownCover = b;
                showCover(b);
                coverHint.setText("هتتحفظ عند الحفظ • " + (b.length / 1024) + " كيلوبايت");
            } catch (Throwable t) {
                Toast.makeText(this, "مشكلة في الصورة: " + t.getMessage(), Toast.LENGTH_LONG).show();
            }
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

    /** Keeps embedded art reasonable: longest side 1000 px, JPEG. */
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

    // ------------------------------------------------------------- actions

    private static final int REQ_WRITE = 31;
    private TagData pendingWant;
    private int pendingAction;

    /** Collects the form and asks the system for write access to this one file. */
    private void save() {
        if (busy) return;
        TagData want = new TagData();
        want.title = fTitle.getText().toString();
        want.artist = fArtist.getText().toString();
        want.album = fAlbum.getText().toString();
        want.albumArtist = fAlbumArtist.getText().toString();
        want.year = fYear.getText().toString();
        want.genre = fGenre.getText().toString();
        want.track = fTrack.getText().toString();
        want.cover = newCover;
        want.coverMime = newCoverMime;
        want.removeCover = removeCover;
        pendingWant = want;
        beginAction(1, "بيحفظ في الملف...");
    }

    /**
     * Android 11+ gives write access to someone else's music file one file at a time,
     * through the system's own dialog. Nothing broader is requested.
     */
    private void beginAction(int action, String msg) {
        pendingAction = action;
        if (Build.VERSION.SDK_INT >= 30) {
            Uri row = FileIo.rowUri(this, path);
            if (row != null) {
                try {
                    PendingIntent pi = MediaStore.createWriteRequest(getContentResolver(), Collections.singletonList(row));
                    startIntentSenderForResult(pi.getIntentSender(), REQ_WRITE, null, 0, 0, 0);
                    return;
                } catch (Throwable ignored) {
                }
            }
        }
        runAction(action, msg);
    }

    private void runAction(final int action, String msg) {
        final TagData want = pendingWant;
        if (want == null) {
            Toast.makeText(this, "افتح الأغنية تاني وجرّب", Toast.LENGTH_SHORT).show();
            return;
        }
        setBusy(true, msg);
        io.execute(new Runnable() {
            public void run() {
                final File target = new File(path);
                final Uri row = FileIo.rowUri(EditorActivity.this, path);
                String err = null;
                List<Change> changes = null;
                MediaRefresh.Verdict verdict = null;
                File backup = null;
                boolean wrote = false;
                TagData restored = null;
                try {
                    if (!target.exists() && row == null) throw new Exception("الملف مش موجود");
                    boolean direct = FileIo.canWriteByPath(path) && row == null;
                    File work = direct ? target : FileIo.copyOut(EditorActivity.this, path, row);

                    if (action == 1) {
                        backup = BackupStore.save(EditorActivity.this, target);
                        TagEngine.Result r = TagEngine.write(work, want);
                        changes = r.changes;
                        if (!direct) FileIo.copyBack(EditorActivity.this, work, path, row);
                        if (!changes.isEmpty() && row != null) FileIo.updateRow(EditorActivity.this, row, want);
                        wrote = !changes.isEmpty();
                    } else {
                        BackupStore.Backup b = BackupStore.latest(EditorActivity.this, path);
                        if (b == null) throw new Exception("مفيش نسخة احتياطية");
                        if (direct) {
                            if (!BackupStore.restore(b.file, target)) throw new Exception("مش قادر أرجّع النسخة");
                        } else {
                            FileIo.copyBack(EditorActivity.this, b.file, path, row);
                        }
                        TagData now = TagEngine.read(target);
                        if (row != null) FileIo.updateRow(EditorActivity.this, row, now);
                        restored = now;
                        wrote = true;
                    }
                    if (!direct) FileIo.deleteQuiet(work);
                    if (wrote) verdict = scanAndWait(restored != null ? restored : want);
                } catch (Throwable t) {
                    err = String.valueOf(t.getMessage());
                }
                final String ferr = err;
                final List<Change> fch = changes;
                final MediaRefresh.Verdict fv = verdict;
                final boolean fbackup = backup != null;
                final int fact = action;
                runOnUiThread(new Runnable() {
                    public void run() {
                        setBusy(false, "");
                        if (ferr != null) {
                            status.setText("الحفظ وقف: " + ferr);
                            new AlertDialog.Builder(EditorActivity.this)
                                    .setTitle("مش قادر أعدّل الملف")
                                    .setMessage("النظام رفض الكتابة في الملف ده.\n\n" + ferr)
                                    .setPositiveButton("تمام", null).show();
                            return;
                        }
                        if (fact == 2) {
                            Toast.makeText(EditorActivity.this, "رجع الملف زي ما كان", Toast.LENGTH_SHORT).show();
                            load();
                            return;
                        }
                        if (fch == null || fch.isEmpty()) {
                            status.setText("مفيش أي حاجة اتغيرت، الملف زي ما هو.");
                            return;
                        }
                        load();
                        showResult(fch, fv, fbackup);
                    }
                });
            }
        });
    }

    private MediaRefresh.Verdict scanAndWait(TagData want) {
        final CountDownLatch latch = new CountDownLatch(1);
        final MediaRefresh.Verdict[] box = new MediaRefresh.Verdict[1];
        MediaRefresh.scanAndVerify(this, path, want.title, want.artist, want.album,
                new MediaRefresh.Callback() {
                    public void onScanned(String p, MediaRefresh.Verdict v) {
                        box[0] = v;
                        latch.countDown();
                    }
                });
        try {
            latch.await(12, TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {
        }
        return box[0];
    }

    private void showResult(List<Change> changes, MediaRefresh.Verdict v, boolean backup) {
        StringBuilder sb = new StringBuilder();
        sb.append("الملف نفسه اتعدّل. دي الحاجات اللي اتغيرت:\n");
        for (Change c : changes) {
            sb.append("\n• ").append(arabic(c.key)).append(": من «").append(value(c)).append("» إلى «").append(value2(c)).append("»");
        }
        sb.append("\n\n");
        if (v == null) {
            sb.append("قاعدة بيانات النظام: مش قادر أتأكد دلوقتي.");
        } else if (v.matches) {
            sb.append("قاعدة بيانات النظام: بقت بالاسم الجديد، والمشغل هيلاقيه على طول.");
        } else if (v.found) {
            sb.append("قاعدة بيانات النظام لسه بتقول: «").append(v.title).append("» — التعديل في الملف، بس النظام محتاج سكان تاني.");
        } else {
            sb.append("قاعدة بيانات النظام: الملف لسه مش مأرشف، التعديل في الملف نفسه وأي مشغل بيقرا الملف هيشوفه.");
        }
        if (backup) sb.append("\n\nفي نسخة من الملف الأصلي محفوظة، وتقدر ترجعها بزر «تراجع».");

        new AlertDialog.Builder(this)
                .setTitle("تم الحفظ")
                .setMessage(sb.toString())
                .setPositiveButton("تمام", null)
                .show();
    }

    private void undo() {
        if (busy) return;
        if (BackupStore.latest(this, path) == null) {
            Toast.makeText(this, "مفيش نسخة احتياطية", Toast.LENGTH_SHORT).show();
            return;
        }
        beginAction(2, "بيرجّع النسخة الأصلية...");
    }

    private void refreshUndo() {
        undoBtn.setVisibility(BackupStore.latest(this, path) != null ? View.VISIBLE : View.GONE);
    }

    private void setBusy(boolean b, String msg) {
        busy = b;
        saveBtn.setEnabled(!b);
        undoBtn.setEnabled(!b);
        coverBtn.setEnabled(!b);
        removeCoverBtn.setEnabled(!b);
        if (msg.length() > 0) status.setText(msg);
        saveBtn.setText(b ? "لحظة..." : "حفظ في الملف");
    }

    private String value(Change c) {
        if (!"cover".equals(c.key)) return c.before;
        return "none".equals(c.before) ? "مفيش صورة" : "صورة قديمة";
    }

    private String value2(Change c) {
        if (!"cover".equals(c.key)) return c.after;
        if ("removed".equals(c.after)) return "اتشالت";
        return "صورة جديدة";
    }

    private String arabic(String key) {
        if ("title".equals(key)) return "اسم الأغنية";
        if ("artist".equals(key)) return "الفنان";
        if ("album".equals(key)) return "الألبوم";
        if ("albumArtist".equals(key)) return "فنان الألبوم";
        if ("year".equals(key)) return "السنة";
        if ("genre".equals(key)) return "النوع";
        if ("track".equals(key)) return "رقم التراك";
        if ("cover".equals(key)) return "الصورة";
        return key;
    }
}
