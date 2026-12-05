package com.nkjeff.bluetoothnotes;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothServerSocket;
import android.bluetooth.BluetoothSocket;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

public class MainActivity extends Activity {
    private static final String PREFS = "black_notes";
    private static final String NOTES_KEY = "notes_json";
    private static final String DEVICE_KEY = "device_id";
    private static final int REQUEST_BLUETOOTH_CONNECT = 301;
    private static final int MAX_SYNC_BYTES = 10 * 1024 * 1024;
    private static final UUID SERVICE_UUID =
            UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");

    private EditText titleInput;
    private EditText contentInput;
    private TextView statusView;
    private LinearLayout noteList;
    private String editingId;
    private volatile boolean syncing;
    private BluetoothServerSocket serverSocket;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        Window window = getWindow();
        window.setStatusBarColor(Color.BLACK);
        window.setNavigationBarColor(Color.BLACK);
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        if (Build.VERSION.SDK_INT >= 29) {
            window.setNavigationBarContrastEnforced(false);
        }

        final int side = dp(18);
        final int vertical = dp(16);

        ScrollView page = new ScrollView(this);
        page.setFillViewport(true);
        page.setBackgroundColor(Color.BLACK);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(side, vertical, side, vertical);
        content.setBackgroundColor(Color.BLACK);
        page.addView(content, new ScrollView.LayoutParams(
                ScrollView.LayoutParams.MATCH_PARENT,
                ScrollView.LayoutParams.WRAP_CONTENT));

        page.setOnApplyWindowInsetsListener((view, insets) -> {
            content.setPadding(side,
                    vertical + insets.getSystemWindowInsetTop(),
                    side,
                    vertical + insets.getSystemWindowInsetBottom());
            return insets;
        });

        TextView heading = text("黑白便签", 27, true);
        content.addView(heading);
        TextView subtitle = text("本地保存 · 蓝牙直连 · 无需网络", 13, false);
        addGap(content, 5);
        content.addView(subtitle);

        addGap(content, 14);
        statusView = text("笔记仅保存在本机。", 13, false);
        content.addView(statusView);
        addGap(content, 12);

        titleInput = new EditText(this);
        titleInput.setSingleLine(true);
        titleInput.setTextColor(Color.WHITE);
        titleInput.setHintTextColor(Color.WHITE);
        titleInput.setTextSize(16);
        titleInput.setHint("标题（可选）");
        titleInput.setPadding(dp(12), dp(10), dp(12), dp(10));
        titleInput.setBackground(outlineBackground());
        titleInput.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        content.addView(titleInput, matchWrap());

        addGap(content, 9);
        contentInput = new EditText(this);
        contentInput.setTextColor(Color.WHITE);
        contentInput.setHintTextColor(Color.WHITE);
        contentInput.setTextSize(16);
        contentInput.setHint("写点什么……");
        contentInput.setGravity(Gravity.TOP | Gravity.START);
        contentInput.setMinLines(4);
        contentInput.setPadding(dp(12), dp(12), dp(12), dp(12));
        contentInput.setBackground(outlineBackground());
        contentInput.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        content.addView(contentInput, matchWrap());

        addGap(content, 10);
        LinearLayout editActions = horizontalRow();
        TextView saveButton = button("保存笔记");
        TextView newButton = button("新建");
        editActions.addView(saveButton, weightedButton());
        addHorizontalGap(editActions, 8);
        editActions.addView(newButton, weightedButton());
        content.addView(editActions);
        saveButton.setOnClickListener(view -> saveNote());
        newButton.setOnClickListener(view -> clearEditor());

        addGap(content, 19);
        content.addView(text("蓝牙同步", 18, true));
        addGap(content, 8);
        LinearLayout syncActions = horizontalRow();
        TextView waitButton = button("等待连接");
        TextView connectButton = button("连接设备");
        syncActions.addView(waitButton, weightedButton());
        addHorizontalGap(syncActions, 8);
        syncActions.addView(connectButton, weightedButton());
        content.addView(syncActions);
        waitButton.setOnClickListener(view -> startServer());
        connectButton.setOnClickListener(view -> showDevicePicker());

        addGap(content, 7);
        content.addView(text("先在系统蓝牙设置中配对两台手机。一台点「等待连接」，另一台点「连接设备」。", 12, false));

        addGap(content, 20);
        content.addView(text("笔记列表", 18, true));
        addGap(content, 8);
        noteList = new LinearLayout(this);
        noteList.setOrientation(LinearLayout.VERTICAL);
        content.addView(noteList, matchWrap());

        setContentView(page);
        refreshNotes();
    }

    private TextView text(String value, int size, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextColor(Color.WHITE);
        view.setTextSize(size);
        if (bold) {
            view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        }
        return view;
    }

    private TextView button(String value) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextColor(Color.WHITE);
        view.setTextSize(14);
        view.setGravity(Gravity.CENTER);
        view.setMinHeight(dp(48));
        view.setPadding(dp(10), dp(8), dp(10), dp(8));
        view.setBackground(outlineBackground());
        view.setClickable(true);
        view.setFocusable(true);
        return view;
    }

    private GradientDrawable outlineBackground() {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(Color.BLACK);
        drawable.setCornerRadius(dp(10));
        drawable.setStroke(dp(1), Color.WHITE);
        return drawable;
    }

    private LinearLayout horizontalRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    private LinearLayout.LayoutParams weightedButton() {
        return new LinearLayout.LayoutParams(0, dp(48), 1f);
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    private void addGap(LinearLayout parent, int heightDp) {
        View gap = new View(this);
        parent.addView(gap, new LinearLayout.LayoutParams(1, dp(heightDp)));
    }

    private void addHorizontalGap(LinearLayout parent, int widthDp) {
        View gap = new View(this);
        parent.addView(gap, new LinearLayout.LayoutParams(dp(widthDp), 1));
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private void saveNote() {
        String title = titleInput.getText().toString().trim();
        String body = contentInput.getText().toString().trim();
        if (title.isEmpty() && body.isEmpty()) {
            toast("先写一点内容再保存");
            return;
        }

        JSONArray notes = loadNotes();
        JSONObject target = null;
        if (editingId != null) {
            for (int i = 0; i < notes.length(); i++) {
                JSONObject item = notes.optJSONObject(i);
                if (item != null && editingId.equals(item.optString("id"))) {
                    target = item;
                    break;
                }
            }
        }

        if (target == null) {
            target = new JSONObject();
            try {
                target.put("id", UUID.randomUUID().toString());
                notes.put(target);
            } catch (JSONException ignored) {
            }
        }

        try {
            target.put("title", title);
            target.put("content", body);
            target.put("updatedAt", System.currentTimeMillis());
            target.put("deviceId", getLocalDeviceId());
            target.put("deleted", false);
        } catch (JSONException error) {
            toast("保存失败：" + error.getMessage());
            return;
        }

        storeNotes(notes);
        clearEditor();
        refreshNotes();
        setStatus("已保存到本机");
    }

    private void clearEditor() {
        editingId = null;
        titleInput.setText("");
        contentInput.setText("");
        titleInput.clearFocus();
        contentInput.clearFocus();
    }

    private void loadIntoEditor(JSONObject item) {
        editingId = item.optString("id", null);
        titleInput.setText(item.optString("title", ""));
        contentInput.setText(item.optString("content", ""));
        titleInput.requestFocus();
        titleInput.setSelection(titleInput.length());
        setStatus("正在编辑笔记");
    }

    private void deleteNote(JSONObject item) {
        String id = item.optString("id");
        JSONArray notes = loadNotes();
        for (int i = 0; i < notes.length(); i++) {
            JSONObject current = notes.optJSONObject(i);
            if (current != null && id.equals(current.optString("id"))) {
                try {
                    current.put("deleted", true);
                    current.put("updatedAt", System.currentTimeMillis());
                    current.put("deviceId", getLocalDeviceId());
                } catch (JSONException ignored) {
                }
                break;
            }
        }
        storeNotes(notes);
        if (id.equals(editingId)) {
            clearEditor();
        }
        refreshNotes();
        setStatus("已删除；删除记录会在下次蓝牙同步时传递");
    }

    private JSONArray loadNotes() {
        String raw = getPreferences(0).getString(NOTES_KEY, "[]");
        try {
            return new JSONArray(raw);
        } catch (JSONException error) {
            return new JSONArray();
        }
    }

    private void storeNotes(JSONArray notes) {
        getPreferences(0).edit().putString(NOTES_KEY, notes.toString()).apply();
    }

    private String getLocalDeviceId() {
        String id = getPreferences(0).getString(DEVICE_KEY, null);
        if (id == null || id.isEmpty()) {
            id = UUID.randomUUID().toString();
            getPreferences(0).edit().putString(DEVICE_KEY, id).apply();
        }
        return id;
    }

    private void refreshNotes() {
        if (noteList == null) return;
        noteList.removeAllViews();

        List<JSONObject> visible = new ArrayList<>();
        JSONArray notes = loadNotes();
        for (int i = 0; i < notes.length(); i++) {
            JSONObject item = notes.optJSONObject(i);
            if (item != null && !item.optBoolean("deleted", false)) {
                visible.add(item);
            }
        }
        Collections.sort(visible, (first, second) ->
                Long.compare(second.optLong("updatedAt"), first.optLong("updatedAt")));

        if (visible.isEmpty()) {
            TextView empty = text("还没有笔记", 14, false);
            empty.setPadding(0, dp(10), 0, dp(10));
            noteList.addView(empty);
        }

        for (JSONObject item : visible) {
            LinearLayout row = horizontalRow();
            row.setBackground(outlineBackground());
            row.setPadding(dp(11), dp(8), dp(8), dp(8));
            LinearLayout.LayoutParams rowParams = matchWrap();
            rowParams.bottomMargin = dp(8);
            noteList.addView(row, rowParams);

            LinearLayout noteText = new LinearLayout(this);
            noteText.setOrientation(LinearLayout.VERTICAL);
            noteText.setPadding(0, dp(2), dp(8), dp(2));
            row.addView(noteText, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            String title = item.optString("title", "").trim();
            if (title.isEmpty()) title = "无标题";
            TextView titleView = text(title, 16, true);
            noteText.addView(titleView);

            String preview = item.optString("content", "").replace('\n', ' ').trim();
            if (preview.length() > 90) preview = preview.substring(0, 90) + "…";
            if (!preview.isEmpty()) {
                TextView previewView = text(preview, 13, false);
                LinearLayout.LayoutParams previewParams = matchWrap();
                previewParams.topMargin = dp(4);
                noteText.addView(previewView, previewParams);
            }

            noteText.setClickable(true);
            noteText.setOnClickListener(view -> loadIntoEditor(item));

            TextView delete = button("删除");
            row.addView(delete, new LinearLayout.LayoutParams(dp(62), dp(42)));
            delete.setOnClickListener(view -> new AlertDialog.Builder(this)
                    .setTitle("删除这条笔记？")
                    .setMessage("删除记录会保留用于同步到另一台手机。")
                    .setNegativeButton("取消", null)
                    .setPositiveButton("删除", (dialog, which) -> deleteNote(item))
                    .show());
        }
        setStatus("本机保存 · " + visible.size() + " 条笔记");
    }

    private BluetoothAdapter bluetoothAdapter() {
        return BluetoothAdapter.getDefaultAdapter();
    }

    private boolean hasBluetoothPermission() {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.S
                || checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                == PackageManager.PERMISSION_GRANTED;
    }

    private boolean ensureBluetoothReady() {
        BluetoothAdapter adapter = bluetoothAdapter();
        if (adapter == null) {
            toast("这台设备不支持蓝牙");
            return false;
        }
        if (!hasBluetoothPermission()) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT},
                        REQUEST_BLUETOOTH_CONNECT);
            }
            setStatus("请允许蓝牙连接权限，然后重新点击同步");
            return false;
        }
        try {
            if (!adapter.isEnabled()) {
                toast("请先在系统设置中打开蓝牙");
                return false;
            }
        } catch (SecurityException error) {
            toast("没有蓝牙权限，请允许后重试");
            return false;
        }
        return true;
    }

    private void startServer() {
        if (!ensureBluetoothReady()) return;
        if (syncing) {
            toast("正在同步，请稍候");
            return;
        }

        syncing = true;
        setStatus("正在开启蓝牙接收……");
        new Thread(() -> {
            BluetoothServerSocket localServer = null;
            BluetoothSocket socket = null;
            try {
                localServer = bluetoothAdapter().listenUsingRfcommWithServiceRecord(
                        "黑白蓝牙便签", SERVICE_UUID);
                serverSocket = localServer;
                runOnUiThread(() -> setStatus("等待另一台手机连接……"));
                socket = localServer.accept();
                runOnUiThread(() -> setStatus("设备已连接，正在交换笔记……"));
                exchangeNotes(socket);
                showSyncFinished();
            } catch (Exception error) {
                showSyncError(error);
            } finally {
                closeQuietly(socket);
                closeQuietly(localServer);
                serverSocket = null;
                syncing = false;
            }
        }, "notes-bt-server").start();
    }

    private void showDevicePicker() {
        if (!ensureBluetoothReady()) return;
        if (syncing) {
            toast("正在同步，请稍候");
            return;
        }

        try {
            Set<BluetoothDevice> paired = bluetoothAdapter().getBondedDevices();
            List<BluetoothDevice> devices = new ArrayList<>(paired);
            Collections.sort(devices, Comparator.comparing(device -> safeDeviceName(device)));
            if (devices.isEmpty()) {
                toast("请先在手机系统蓝牙设置中配对另一台手机");
                return;
            }

            String[] labels = new String[devices.size()];
            for (int i = 0; i < devices.size(); i++) {
                BluetoothDevice device = devices.get(i);
                labels[i] = safeDeviceName(device) + "\n" + device.getAddress();
            }

            new AlertDialog.Builder(this)
                    .setTitle("选择已配对的手机")
                    .setItems(labels, (dialog, which) -> connectTo(devices.get(which)))
                    .setNegativeButton("取消", null)
                    .show();
        } catch (SecurityException error) {
            toast("读取已配对设备失败，请检查蓝牙权限");
        }
    }

    private String safeDeviceName(BluetoothDevice device) {
        try {
            String name = device.getName();
            return name == null || name.trim().isEmpty() ? "蓝牙设备" : name;
        } catch (SecurityException error) {
            return "蓝牙设备";
        }
    }

    private void connectTo(BluetoothDevice device) {
        if (syncing) return;
        syncing = true;
        setStatus("正在连接 " + safeDeviceName(device) + "……");

        new Thread(() -> {
            BluetoothSocket socket = null;
            try {
                socket = device.createRfcommSocketToServiceRecord(SERVICE_UUID);
                socket.connect();
                runOnUiThread(() -> setStatus("已连接，正在交换笔记……"));
                exchangeNotes(socket);
                showSyncFinished();
            } catch (Exception error) {
                showSyncError(error);
            } finally {
                closeQuietly(socket);
                syncing = false;
            }
        }, "notes-bt-client").start();
    }

    private void exchangeNotes(BluetoothSocket socket) throws IOException, JSONException {
        DataOutputStream output = new DataOutputStream(
                new BufferedOutputStream(socket.getOutputStream()));
        DataInputStream input = new DataInputStream(
                new BufferedInputStream(socket.getInputStream()));

        byte[] mine = loadNotes().toString().getBytes(StandardCharsets.UTF_8);
        if (mine.length > MAX_SYNC_BYTES) {
            throw new IOException("本机笔记数据超过同步上限");
        }

        // Both phones send first, then read, so the same protocol works on either side.
        output.writeInt(mine.length);
        output.write(mine);
        output.flush();

        int length = input.readInt();
        if (length < 2 || length > MAX_SYNC_BYTES) {
            throw new IOException("对方发送的数据大小异常");
        }
        byte[] theirs = new byte[length];
        input.readFully(theirs);

        JSONArray remote = new JSONArray(new String(theirs, StandardCharsets.UTF_8));
        mergeNotes(remote);
    }

    private void mergeNotes(JSONArray remote) {
        Map<String, JSONObject> merged = new TreeMap<>();

        JSONArray local = loadNotes();
        for (int i = 0; i < local.length(); i++) {
            JSONObject note = local.optJSONObject(i);
            if (note != null) chooseNote(merged, note);
        }
        for (int i = 0; i < remote.length(); i++) {
            JSONObject note = remote.optJSONObject(i);
            if (note != null && note.has("id")) chooseNote(merged, note);
        }

        JSONArray result = new JSONArray();
        for (JSONObject note : merged.values()) {
            result.put(note);
        }
        storeNotes(result);
    }

    private void chooseNote(Map<String, JSONObject> target, JSONObject candidate) {
        String id = candidate.optString("id", "");
        if (id.isEmpty()) return;

        JSONObject existing = target.get(id);
        if (existing == null || compareVersions(candidate, existing) > 0) {
            target.put(id, candidate);
        }
    }

    private int compareVersions(JSONObject first, JSONObject second) {
        int time = Long.compare(first.optLong("updatedAt"), second.optLong("updatedAt"));
        if (time != 0) return time;

        int device = first.optString("deviceId", "")
                .compareTo(second.optString("deviceId", ""));
        if (device != 0) return device;

        String firstText = first.optString("title", "") + "\n"
                + first.optString("content", "") + "\n"
                + first.optBoolean("deleted", false);
        String secondText = second.optString("title", "") + "\n"
                + second.optString("content", "") + "\n"
                + second.optBoolean("deleted", false);
        return firstText.compareTo(secondText);
    }

    private void showSyncFinished() {
        runOnUiThread(() -> {
            refreshNotes();
            setStatus("蓝牙同步完成");
            toast("同步完成");
        });
    }

    private void showSyncError(Exception error) {
        String detail = error.getMessage();
        if (detail == null || detail.trim().isEmpty()) {
            detail = error.getClass().getSimpleName();
        }
        final String message = detail;
        runOnUiThread(() -> {
            setStatus("同步失败：" + message);
            toast("同步失败：" + message);
        });
    }

    private void setStatus(String message) {
        if (statusView != null) statusView.setText(message);
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    private void closeQuietly(BluetoothSocket socket) {
        if (socket == null) return;
        try {
            socket.close();
        } catch (IOException ignored) {
        }
    }

    private void closeQuietly(BluetoothServerSocket socket) {
        if (socket == null) return;
        try {
            socket.close();
        } catch (IOException ignored) {
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_BLUETOOTH_CONNECT) {
            if (grantResults.length > 0
                    && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                setStatus("蓝牙权限已允许，请重新点击同步");
            } else {
                setStatus("蓝牙连接权限未允许，无法使用同步功能");
            }
        }
    }

    @Override
    protected void onDestroy() {
        closeQuietly(serverSocket);
        super.onDestroy();
    }
}
