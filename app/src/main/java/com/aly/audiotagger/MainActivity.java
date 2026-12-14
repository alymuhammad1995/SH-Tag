package com.aly.audiotagger;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {

    private ListView list;
    private EditText search;
    private TextView count, empty;
    private LinearLayout permCard;
    private TextView permTitle, permBody;
    private Button permButton;
    private final List<AudioRepo.Item> all = new ArrayList<AudioRepo.Item>();
    private final List<AudioRepo.Item> shown = new ArrayList<AudioRepo.Item>();
    private Adapter adapter;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(Fmt.PRIMARY_DARK);
        setContentView(buildUi());
        requestIfNeeded();
    }

    @Override
    protected void onResume() {
        super.onResume();
        updatePermCard();
        if (hasRead()) load();
    }

    // ------------------------------------------------------------- interface

    private View buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Fmt.BG);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setBackgroundColor(Fmt.PRIMARY);
        int p = Fmt.dp(this, 20);
        header.setPadding(p, Fmt.dp(this, 22), p, Fmt.dp(this, 18));

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = Fmt.text(this, "وسوم الأغاني", 23, 0xFFFFFFFF, true);
        titleRow.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView refresh = Fmt.text(this, "تحديث", 14, 0xFFD6EDE6, false);
        refresh.setPadding(Fmt.dp(this, 10), Fmt.dp(this, 6), Fmt.dp(this, 10), Fmt.dp(this, 6));
        refresh.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                load();
                Toast.makeText(MainActivity.this, "بيقرا الأغاني من جديد", Toast.LENGTH_SHORT).show();
            }
        });
        titleRow.addView(refresh);
        header.addView(titleRow);

        TextView sub = Fmt.text(this, "اختار أغنية تعدّل اسمها وفنانها وصورتها، والتعديل بيتكتب في الملف نفسه.", 13, 0xFFCFE6DF, false);
        sub.setPadding(0, Fmt.dp(this, 6), 0, 0);
        header.addView(sub);
        root.addView(header);

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(p, Fmt.dp(this, 14), p, 0);
        root.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // permission card
        permCard = new LinearLayout(this);
        permCard.setOrientation(LinearLayout.VERTICAL);
        permCard.setBackground(Fmt.round(Fmt.CARD, 16, this));
        permCard.setPadding(Fmt.dp(this, 16), Fmt.dp(this, 16), Fmt.dp(this, 16), Fmt.dp(this, 16));
        permTitle = Fmt.text(this, "", 16, Fmt.TEXT, true);
        permCard.addView(permTitle);
        permBody = Fmt.text(this, "", 13, Fmt.MUTED, false);
        permBody.setPadding(0, Fmt.dp(this, 6), 0, Fmt.dp(this, 12));
        permCard.addView(permBody);
        permButton = new Button(this);
        permButton.setAllCaps(false);
        permButton.setTextSize(15);
        permButton.setTextColor(0xFFFFFFFF);
        permButton.setBackground(Fmt.round(Fmt.PRIMARY, 12, this));
        permButton.setPadding(0, Fmt.dp(this, 10), 0, Fmt.dp(this, 10));
        permButton.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                requestIfNeeded();
            }
        });
        permCard.addView(permButton);
        permCard.setVisibility(View.GONE);
        body.addView(permCard);

        search = new EditText(this);
        search.setHint("ابحث باسم الأغنية أو الفنان");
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
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.topMargin = Fmt.dp(this, 4);
        body.addView(search, sp);

        count = Fmt.text(this, "", 12, Fmt.MUTED, false);
        count.setPadding(0, Fmt.dp(this, 12), 0, Fmt.dp(this, 6));
        body.addView(count);

        empty = Fmt.text(this, "مفيش أغاني ظاهرة دلوقتي.", 14, Fmt.MUTED, false);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(0, Fmt.dp(this, 40), 0, 0);
        empty.setVisibility(View.GONE);
        body.addView(empty);

        list = new ListView(this);
        list.setDivider(null);
        list.setDividerHeight(Fmt.dp(this, 8));
        list.setSelector(new android.graphics.drawable.ColorDrawable(0));
        adapter = new Adapter();
        list.setAdapter(adapter);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> parent, View view, int pos, long id) {
                AudioRepo.Item it = shown.get(pos);
                Intent i = new Intent(MainActivity.this, EditorActivity.class);
                i.putExtra("path", it.path);
                startActivity(i);
            }
        });
        body.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        // Nothing takes focus on open: the keyboard stays away until he taps the search field.
        root.setFocusableInTouchMode(true);
        root.requestFocus();
        return root;
    }

    private class Adapter extends BaseAdapter {
        public int getCount() { return shown.size(); }
        public Object getItem(int i) { return shown.get(i); }
        public long getItemId(int i) { return shown.get(i).id; }

        public View getView(int pos, View reuse, ViewGroup parent) {
            LinearLayout row = new LinearLayout(MainActivity.this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(Fmt.round(Fmt.CARD, 14, MainActivity.this));
            row.setPadding(Fmt.dp(MainActivity.this, 14), Fmt.dp(MainActivity.this, 12),
                    Fmt.dp(MainActivity.this, 14), Fmt.dp(MainActivity.this, 12));

            AudioRepo.Item it = shown.get(pos);

            LinearLayout col = new LinearLayout(MainActivity.this);
            col.setOrientation(LinearLayout.VERTICAL);
            TextView t = Fmt.text(MainActivity.this, it.title, 16, Fmt.TEXT, true);
            t.setMaxLines(1);
            t.setEllipsize(android.text.TextUtils.TruncateAt.END);
            col.addView(t);
            String sub = it.artist.length() > 0 ? it.artist : "فنان غير معروف";
            if (it.album.length() > 0) sub += " • " + it.album;
            TextView s = Fmt.text(MainActivity.this, sub, 13, Fmt.MUTED, false);
            s.setMaxLines(1);
            s.setEllipsize(android.text.TextUtils.TruncateAt.END);
            s.setPadding(0, Fmt.dp(MainActivity.this, 3), 0, 0);
            col.addView(s);
            row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView chip = Fmt.text(MainActivity.this, it.ext().toUpperCase(Locale.ROOT), 11, Fmt.PRIMARY, true);
            chip.setBackground(Fmt.round(0xFFEAF3F0, 8, MainActivity.this));
            chip.setPadding(Fmt.dp(MainActivity.this, 8), Fmt.dp(MainActivity.this, 4),
                    Fmt.dp(MainActivity.this, 8), Fmt.dp(MainActivity.this, 4));
            row.addView(chip);
            return row;
        }
    }

    // ------------------------------------------------------------- data

    private void load() {
        if (!hasRead()) return;
        new Thread(new Runnable() {
            public void run() {
                final List<AudioRepo.Item> items = AudioRepo.load(MainActivity.this);
                runOnUiThread(new Runnable() {
                    public void run() {
                        all.clear();
                        all.addAll(items);
                        filter(search.getText().toString());
                    }
                });
            }
        }).start();
    }

    private void filter(String q) {
        String s = q == null ? "" : q.trim().toLowerCase(Locale.ROOT);
        shown.clear();
        for (AudioRepo.Item it : all) {
            if (s.length() == 0 || it.title.toLowerCase(Locale.ROOT).contains(s)
                    || it.artist.toLowerCase(Locale.ROOT).contains(s)
                    || it.album.toLowerCase(Locale.ROOT).contains(s)) {
                shown.add(it);
            }
        }
        adapter.notifyDataSetChanged();
        count.setText(all.isEmpty() ? "" : ("عندك " + all.size() + " ملف صوتي" + (s.length() > 0 ? " • ظاهر " + shown.size() : "")));
        empty.setVisibility(shown.isEmpty() ? View.VISIBLE : View.GONE);
        list.setVisibility(shown.isEmpty() ? View.GONE : View.VISIBLE);
    }

    // ------------------------------------------------------------- permissions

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
        updatePermCard();
        if (hasRead()) load();
    }

    private void updatePermCard() {
        if (hasRead()) {
            permCard.setVisibility(View.GONE);
            return;
        }
        permCard.setVisibility(View.VISIBLE);
        permTitle.setText("محتاج إذن يقرا الأغاني");
        permBody.setText("التطبيق بيقرا قائمة الأغاني من التليفون عشان تعرف تختار منها. مفيش حاجة بتترفع ولا بتطلع بره الجهاز. وإذن التعديل بيتاخد ملف ملف وقت الحفظ.");
        permButton.setText("اسمح بالقراءة");
    }

}
