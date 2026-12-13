package com.resonance.player;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.Toast;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;

public class PlaylistsActivity extends Activity {

    private static final int REQUEST_EXPORT_PLAYLISTS = 201;
    private static final int REQUEST_IMPORT_PLAYLISTS = 202;
    private static final int MAX_BACKUP_SIZE = 2 * 1024 * 1024;
    private ListView listPlaylists;
    private Button btnCreatePlaylist, btnBack, btnExportPlaylists, btnImportPlaylists;
    private DatabaseHelper dbHelper;
    private ArrayList<Playlist> playlists;
    private ArrayAdapter<String> adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_playlists);
        
        dbHelper = new DatabaseHelper(this);
        
        initViews();
        loadPlaylists();
    }
    
    private void initViews() {
        listPlaylists = (ListView) findViewById(R.id.listPlaylists);
        btnCreatePlaylist = (Button) findViewById(R.id.btnCreatePlaylist);
        btnBack = (Button) findViewById(R.id.btnBack);
        btnExportPlaylists = (Button) findViewById(R.id.btnExportPlaylists);
        btnImportPlaylists = (Button) findViewById(R.id.btnImportPlaylists);
        
        btnCreatePlaylist.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showCreatePlaylistDialog();
            }
        });
        
        btnBack.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });

        btnExportPlaylists.setOnClickListener(v -> {
            new AlertDialog.Builder(this)
                    .setTitle("خروجی پشتیبان")
                    .setMessage("فایل پشتیبان شامل مسیر محلی آهنگ‌هاست. آن را فقط در مکانی امن ذخیره یا به‌اشتراک بگذارید.")
                    .setPositiveButton("ادامه", (dialog, which) -> {
                        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                        intent.addCategory(Intent.CATEGORY_OPENABLE);
                        intent.setType("application/json");
                        intent.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                        intent.putExtra(Intent.EXTRA_TITLE, "resonance-playlists.json");
                        startActivityForResult(intent, REQUEST_EXPORT_PLAYLISTS);
                    })
                    .setNegativeButton("لغو", null)
                    .show();
        });

        btnImportPlaylists.setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("application/json");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivityForResult(intent, REQUEST_IMPORT_PLAYLISTS);
        });
        
        listPlaylists.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                openPlaylistDetails(position);
            }
        });
        
        listPlaylists.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            @Override
            public boolean onItemLongClick(AdapterView<?> parent, View view, int position, long id) {
                showPlaylistOptions(position);
                return true;
            }
        });
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (requestCode == REQUEST_EXPORT_PLAYLISTS) {
            exportPlaylists(uri);
        } else if (requestCode == REQUEST_IMPORT_PLAYLISTS) {
            importPlaylists(uri);
        }
    }

    private void exportPlaylists(Uri uri) {
        try {
            String json = dbHelper.exportPlaylistsJson();
            if (json.getBytes(StandardCharsets.UTF_8).length > MAX_BACKUP_SIZE) {
                throw new IllegalStateException("Playlist backup exceeds the size limit");
            }
            try (OutputStream output = getContentResolver().openOutputStream(uri, "wt")) {
                if (output == null) throw new IllegalStateException("Backup destination is unavailable");
                output.write(json.getBytes(StandardCharsets.UTF_8));
                output.flush();
            }
            Toast.makeText(this, "پشتیبان پلی‌لیست‌ها ذخیره شد.", Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this, "ذخیرهٔ پشتیبان ناموفق بود.", Toast.LENGTH_LONG).show();
            android.util.Log.e("PlaylistsActivity", "Playlist backup export failed", e);
        }
    }

    private void importPlaylists(Uri uri) {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (InputStream input = getContentResolver().openInputStream(uri)) {
                if (input == null) throw new IllegalStateException("Backup file is unavailable");
                byte[] buffer = new byte[8192];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    if (bytes.size() + count > MAX_BACKUP_SIZE) {
                        throw new IllegalArgumentException("Playlist backup exceeds the size limit");
                    }
                    bytes.write(buffer, 0, count);
                }
            }
            int count = dbHelper.importPlaylistsJson(
                    new String(bytes.toByteArray(), StandardCharsets.UTF_8));
            loadPlaylists();
            Toast.makeText(this, count + " پلی‌لیست بازیابی شد.", Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this, "بازیابی ناموفق بود؛ فایل پشتیبان معتبر نیست.",
                    Toast.LENGTH_LONG).show();
            android.util.Log.e("PlaylistsActivity", "Playlist backup import failed", e);
        }
    }
    
    private void loadPlaylists() {
        playlists = dbHelper.getAllPlaylists();
        
        ArrayList<String> displayList = new ArrayList<>();
        for (Playlist playlist : playlists) {
            displayList.add(playlist.name + "\n" + playlist.getInfo());
        }
        
        adapter = new ArrayAdapter<String>(
                this, 
                android.R.layout.simple_list_item_1, 
                displayList);
        
        listPlaylists.setAdapter(adapter);
        
        if (playlists.isEmpty()) {
            Toast.makeText(this, "هنوز پلی‌لیستی ایجاد نکرده‌اید", Toast.LENGTH_SHORT).show();
        }
    }
    
    private void showCreatePlaylistDialog() {
        final EditText inputName = new EditText(this);
        inputName.setInputType(InputType.TYPE_CLASS_TEXT);
        inputName.setHint("نام پلی‌لیست");
        
        final EditText inputDesc = new EditText(this);
        inputDesc.setInputType(InputType.TYPE_CLASS_TEXT);
        inputDesc.setHint("توضیحات (اختیاری)");
        
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(50, 20, 50, 20);
        layout.addView(inputName);
        layout.addView(inputDesc);
        
        new AlertDialog.Builder(this)
            .setTitle("ایجاد پلی‌لیست جدید")
            .setView(layout)
            .setPositiveButton("ایجاد", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface dialog, int whichButton) {
                    String name = inputName.getText().toString().trim();
                    String desc = inputDesc.getText().toString().trim();
                    
                    if (name.isEmpty()) {
                        Toast.makeText(PlaylistsActivity.this, 
                            "نام پلی‌لیست را وارد کنید", 
                            Toast.LENGTH_SHORT).show();
                        return;
                    }
                    
                    // چک کردن تکراری نبودن نام
                    for (Playlist p : playlists) {
                        if (p.name.equalsIgnoreCase(name)) {
                            Toast.makeText(PlaylistsActivity.this, 
                                "پلی‌لیستی با این نام وجود دارد", 
                                Toast.LENGTH_SHORT).show();
                            return;
                        }
                    }
                    
                    Playlist newPlaylist = new Playlist(name, desc);
                    long id = dbHelper.addPlaylist(newPlaylist);
                    
                    if (id != -1) {
                        newPlaylist.id = id;
                        playlists.add(newPlaylist);
                        loadPlaylists();
                    }
                }
            })
            .setNegativeButton("لغو", null)
            .show();
    }
    
    private void openPlaylistDetails(int position) {
        if (position < 0 || position >= playlists.size()) return;
        
        Playlist playlist = playlists.get(position);
        Intent intent = new Intent(this, PlaylistDetailsActivity.class);
        intent.putExtra("playlist_id", playlist.id);
        intent.putExtra("playlist_name", playlist.name);
        startActivity(intent);
    }
    
    private void showPlaylistOptions(final int position) {
        if (position < 0 || position >= playlists.size()) return;
        
        final Playlist playlist = playlists.get(position);
        final CharSequence[] options = {"ویرایش", "حذف", "لغو"};
        
        new AlertDialog.Builder(this)
            .setTitle(playlist.name)
            .setItems(options, new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface dialog, int which) {
                    switch (which) {
                        case 0: // ویرایش
                            editPlaylist(playlist);
                            break;
                        case 1: // حذف
                            deletePlaylist(position);
                            break;
                    }
                }
            })
            .show();
    }
    
    private void editPlaylist(final Playlist playlist) {
        final EditText inputName = new EditText(this);
        inputName.setInputType(InputType.TYPE_CLASS_TEXT);
        inputName.setText(playlist.name);
        
        final EditText inputDesc = new EditText(this);
        inputDesc.setInputType(InputType.TYPE_CLASS_TEXT);
        inputDesc.setText(playlist.description);
        
        // تغییر نام متغیر از layout به layoutEdit برای جلوگیری از تداخل نام
        LinearLayout layoutEdit = new LinearLayout(this);
        layoutEdit.setOrientation(LinearLayout.VERTICAL);
        layoutEdit.setPadding(50, 20, 50, 20);
        layoutEdit.addView(inputName);
        layoutEdit.addView(inputDesc);
        
        new AlertDialog.Builder(this)
            .setTitle("ویرایش پلی‌لیست")
            .setView(layoutEdit)
            .setPositiveButton("ذخیره", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface dialog, int whichButton) {
                    String newName = inputName.getText().toString().trim();
                    String newDesc = inputDesc.getText().toString().trim();
                    
                    if (newName.isEmpty()) {
                        Toast.makeText(PlaylistsActivity.this, 
                            "نام پلی‌لیست را وارد کنید", 
                            Toast.LENGTH_SHORT).show();
                        return;
                    }
                    
                    // چک کردن تکراری نبودن نام (به جز خودش)
                    for (Playlist p : playlists) {
                        if (p.id != playlist.id && p.name.equalsIgnoreCase(newName)) {
                            Toast.makeText(PlaylistsActivity.this, 
                                "پلی‌لیستی با این نام وجود دارد", 
                                Toast.LENGTH_SHORT).show();
                            return;
                        }
                    }
                    
                    playlist.name = newName;
                    playlist.description = newDesc;
                    
                    boolean success = dbHelper.updatePlaylist(playlist);
                    if (success) {
                        Toast.makeText(PlaylistsActivity.this, 
                            "پلی‌لیست ویرایش شد", 
                            Toast.LENGTH_SHORT).show();
                        loadPlaylists();
                    }
                }
            })
            .setNegativeButton("لغو", null)
            .show();
    }
    
    private void deletePlaylist(final int position) {
        if (position < 0 || position >= playlists.size()) return;
        
        final Playlist playlist = playlists.get(position);
        
        new AlertDialog.Builder(this)
            .setTitle("حذف پلی‌لیست")
            .setMessage("آیا مطمئنید که می‌خواهید پلی‌لیست \"" + playlist.name + "\" را حذف کنید؟")
            .setPositiveButton("حذف", new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface dialog, int which) {
                    boolean success = dbHelper.deletePlaylist(playlist.id);
                    if (success) {
                        Toast.makeText(PlaylistsActivity.this, 
                            "پلی‌لیست حذف شد", 
                            Toast.LENGTH_SHORT).show();
                        playlists.remove(position);
                        loadPlaylists();
                    } else {
                        Toast.makeText(PlaylistsActivity.this, 
                            "خطا در حذف پلی‌لیست", 
                            Toast.LENGTH_SHORT).show();
                    }
                }
            })
            .setNegativeButton("لغو", null)
            .show();
    }
}