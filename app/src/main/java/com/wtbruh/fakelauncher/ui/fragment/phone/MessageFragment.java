package com.wtbruh.fakelauncher.ui.fragment.phone;

import android.Manifest;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.ContactsContract;
import android.util.Log;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.wtbruh.fakelauncher.R;
import com.wtbruh.fakelauncher.ui.fragment.BaseFragment;
import com.wtbruh.fakelauncher.ui.view.TwoLineAdapter;
import com.wtbruh.fakelauncher.utils.PhoneUiMemory;
import com.wtbruh.fakelauncher.utils.PrivilegeProvider;
import com.wtbruh.fakelauncher.utils.UIHelper;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 短信会话列表（按 HTML 原型）：
 * 标题「短信」+ 右上角 序号/总数；两行 姓名/号码 + 时间/摘要，整行蓝底；
 * 上下键循环选择；中键打开会话；绿键模拟呼叫当前会话号码；
 * 左软键选项：写新短信 / 打开 / 删除会话；右软键返回。
 */
public class MessageFragment extends BaseFragment {

    private final static String TAG = MessageFragment.class.getSimpleName();
    private final static String KEY_CURSOR_THREAD = "sms_cursor_thread";
    private final static String KEY_CURSOR_INDEX = "sms_cursor_index";
    private final static String KEY_CURSOR_OFFSET = "sms_cursor_offset";

    public static final String URI_HEADER = "content://sms/";
    public static final String URI_HEADER_TCL = "content://cmdc-sms/";
    public static final String PATH_INBOX = "inbox";
    public static final String PATH_SEND = "sent";
    public static final String PATH_DRAFT = "draft";
    public static final String PATH_OUTBOX = "outbox";
    public static final String PATH_FAILED = "failed";
    public static final String PATH_QUEUED = "queued";

    private static final String[] PROJECTION = {"_id", "thread_id", "address", "body", "date", "type"};

    RecyclerView messageView;
    TwoLineAdapter adapter;
    List<Conversation> conversations = new ArrayList<>();
    List<TwoLineAdapter.Item> displayList = new ArrayList<>();
    private boolean loaded = false;

    public static class Conversation {
        public long threadId;
        public String address = "";
        public String displayName = "";
        public String snippet = "";
        public long date = 0;
        public int count = 0;

        public String title() {
            if (displayName == null || displayName.isEmpty() || displayName.equals(address)) return address;
            return displayName;
        }
    }

    /**
     * 从九宫格新进入短信时清空上次会话光标/滚动记忆，保证第一次进去停在最上面。
     */
    public static void resetEntryMemory() {
        PhoneUiMemory.remove(KEY_CURSOR_THREAD);
        PhoneUiMemory.remove(KEY_CURSOR_INDEX);
        PhoneUiMemory.remove(KEY_CURSOR_OFFSET);
    }

    public MessageFragment() {
    }

    public static MessageFragment newInstance() {
        return new MessageFragment();
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {
        rootView = inflater.inflate(R.layout.fragment_message, container, false);
        messageView = rootView.findViewById(R.id.message_list);
        messageView.setLayoutManager(new LinearLayoutManager(requireContext()));
        messageView.setFocusable(false);
        messageView.setItemAnimator(null);
        return rootView;
    }

    @Override
    public void onResume() {
        super.onResume();
        refreshList();
    }

    @Override
    public void onPause() {
        rememberSelection();
        super.onPause();
    }

    @Override
    public CharSequence getPageTitle() {
        return getString(R.string.menu_sms);
    }

    @Override
    public CharSequence getPageCount() {
        if (!loaded) return null;
        if (adapter == null || conversations.isEmpty()) return "0/0";
        int pos = Math.max(0, Math.min(adapter.getSelectedPosition(), conversations.size() - 1));
        return (pos + 1) + "/" + conversations.size();
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_MENU || keyCode == KeyEvent.KEYCODE_SOFT_LEFT) {
            if (adapter == null || conversations.isEmpty()) {
                composeNew();
                return true;
            }
            rememberSelection();
            showOptionMenu();
            return true;
        }
        if (adapter != null && !conversations.isEmpty()) {
            int position = adapter.getSelectedPosition();
            int n = conversations.size();
            switch (keyCode) {
                case KeyEvent.KEYCODE_DPAD_UP -> {
                    moveSelection((position - 1 + n) % n);
                    return true;
                }
                case KeyEvent.KEYCODE_DPAD_DOWN -> {
                    moveSelection((position + 1) % n);
                    return true;
                }
                case KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_DPAD_CENTER -> {
                    openConversation(getSelectedConversation());
                    return true;
                }
                case KeyEvent.KEYCODE_CALL -> {
                    callConversation(getSelectedConversation());
                    return true;
                }
            }
        }
        return false;
    }

    private void moveSelection(int newPos) {
        messageView.scrollToPosition(newPos);
        adapter.setSelectedPosition(newPos);
        rememberSelection();
        updateTitle();
    }

    private Conversation getSelectedConversation() {
        if (adapter == null) return null;
        int pos = adapter.getSelectedPosition();
        if (pos < 0 || pos >= conversations.size()) return null;
        return conversations.get(pos);
    }

    private void openConversation(Conversation c) {
        if (c == null) return;
        int idx = conversations.indexOf(c);
        if (idx >= 0) {
            PhoneUiMemory.putInt(KEY_CURSOR_INDEX, idx);
            PhoneUiMemory.putString(KEY_CURSOR_THREAD, String.valueOf(c.threadId));
            rememberScroll();
        }
        requireSubActivity().fragmentStarter(MessageDetailFragment.newInstance(new String[]{
                MessageDetailFragment.class.getName(),
                String.valueOf(c.threadId),
                c.address,
                c.displayName
        }));
    }

    private void callConversation(Conversation c) {
        if (c == null || c.address == null || c.address.isEmpty()) return;
        if (UIHelper.dial(requireActivity(), c.address)) {
            UIHelper.showCallingDialog(requireContext(), c.title(), c.address);
        }
    }

    private void refreshList() {
        if (!isAdded() || rootView == null) return;
        loaded = true;
        if (!PrivilegeProvider.checkPermission(requireContext(), Manifest.permission.READ_SMS)) {
            PrivilegeProvider.requestPermission(requireActivity(), Manifest.permission.READ_SMS);
            showEmpty();
            return;
        }
        conversations = loadConversations();
        if (conversations.isEmpty()) {
            showEmpty();
            return;
        }
        int sel = resolveSelection();
        buildDisplayList();
        rootView.findViewById(R.id.message_textHint).setVisibility(View.GONE);
        messageView.setVisibility(View.VISIBLE);
        adapter = new TwoLineAdapter(displayList);
        messageView.setAdapter(adapter);
        if (sel < 0) sel = 0;
        if (sel >= displayList.size()) sel = displayList.size() - 1;
        final int restoreSel = sel;
        adapter.setSelectedPosition(sel);
        if (!PhoneUiMemory.restoreSelectedOffset(messageView, KEY_CURSOR_OFFSET, restoreSel)) {
            messageView.scrollToPosition(restoreSel);
        }
        rememberSelection();
        setFooterBar(L_OPTION, R_DEFAULT);
        updateTitle();
        messageView.post(() -> PhoneUiMemory.restoreSelectedOffset(messageView, KEY_CURSOR_OFFSET, restoreSel));
    }

    private int resolveSelection() {
        String savedThread = PhoneUiMemory.getString(KEY_CURSOR_THREAD, null);
        if (savedThread != null) {
            for (int i = 0; i < conversations.size(); i++) {
                if (savedThread.equals(String.valueOf(conversations.get(i).threadId))) return i;
            }
        }
        int savedIndex = PhoneUiMemory.getInt(KEY_CURSOR_INDEX, -1);
        if (savedIndex >= 0 && savedIndex < conversations.size()) return savedIndex;
        return 0;
    }

    private void rememberSelection() {
        if (adapter == null || conversations.isEmpty()) return;
        int pos = adapter.getSelectedPosition();
        if (pos < 0 || pos >= conversations.size()) return;
        PhoneUiMemory.putInt(KEY_CURSOR_INDEX, pos);
        PhoneUiMemory.putString(KEY_CURSOR_THREAD, String.valueOf(conversations.get(pos).threadId));
        rememberScroll();
    }

    private void rememberScroll() {
        if (adapter == null || messageView == null) return;
        PhoneUiMemory.saveSelectedOffset(messageView, KEY_CURSOR_OFFSET, adapter.getSelectedPosition());
    }

    private void showEmpty() {
        rootView.findViewById(R.id.message_textHint).setVisibility(View.VISIBLE);
        messageView.setVisibility(View.GONE);
        adapter = null;
        setFooterBar(new String[]{LEFT_BTN, "写短信"}, R_DEFAULT);
        updateTitle();
    }

    private void updateTitle() {
        if (!isAdded()) return;
        try {
            requireSubActivity().updateTitleBar();
        } catch (Throwable ignored) {
        }
    }

    private void buildDisplayList() {
        displayList.clear();
        SimpleDateFormat fmt = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());
        for (Conversation c : conversations) {
            String time = fmt.format(new Date(c.date));
            String snippet = c.snippet;
            if (snippet.length() > 30) snippet = snippet.substring(0, 30) + "…";
            displayList.add(new TwoLineAdapter.Item(c.title(), time + "  " + snippet));
        }
    }

    private List<Conversation> loadConversations() {
        List<Conversation> list = new ArrayList<>();
        Map<Long, Conversation> map = new LinkedHashMap<>();
        Cursor cursor = null;
        try {
            cursor = queryFirst(requireContext(), PROJECTION, null, null, "date DESC");
            if (cursor != null) {
                int tidCol = cursor.getColumnIndex("thread_id");
                int addrCol = cursor.getColumnIndex("address");
                int bodyCol = cursor.getColumnIndex("body");
                int dateCol = cursor.getColumnIndex("date");
                while (cursor.moveToNext()) {
                    long tid = tidCol >= 0 ? cursor.getLong(tidCol) : 0;
                    String addr = addrCol >= 0 && !cursor.isNull(addrCol) ? cursor.getString(addrCol) : "";
                    String body = bodyCol >= 0 && !cursor.isNull(bodyCol) ? cursor.getString(bodyCol) : "";
                    long date = dateCol >= 0 && !cursor.isNull(dateCol) ? cursor.getLong(dateCol) : 0;
                    Conversation c = map.get(tid);
                    if (c == null) {
                        c = new Conversation();
                        c.threadId = tid;
                        c.address = addr == null ? "" : addr;
                        c.displayName = resolveName(c.address);
                        c.snippet = body == null ? "" : body.replaceAll("\\s+", " ").trim();
                        c.date = date;
                        map.put(tid, c);
                    }
                    c.count++;
                }
            }
        } catch (Throwable t) {
            Log.e(TAG, "load sms failed", t);
        } finally {
            if (cursor != null) cursor.close();
        }
        list.addAll(map.values());
        Log.d(TAG, "conversation size=" + list.size());
        return list;
    }

    private void showOptionMenu() {
        final Conversation c = getSelectedConversation();
        final boolean has = c != null;
        final String[] selections = has
                ? new String[]{"写新短信", "打开", "删除会话"}
                : new String[]{"写新短信"};
        requireSubActivity().showOptionMenu(selections, (keyCode, event, position, tv) -> {
            if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER
                    || keyCode == KeyEvent.KEYCODE_ENTER
                    || keyCode == KeyEvent.KEYCODE_MENU) {
                requireSubActivity().closeOptionMenu();
                if (position == 0) {
                    composeNew();
                } else if (has && position == 1) {
                    openConversation(c);
                } else if (has && position == 2) {
                    confirmDeleteThread(c);
                }
            }
            return true;
        });
    }

    private void composeNew() {
        requireSubActivity().fragmentStarter(SmsComposeFragment.create(null, false));
    }

    public static boolean insertSentSms(Context ctx, String to, String body) {
        for (String base : new String[]{"content://cmdc-sms/sent", "content://cmdc-sms/", "content://sms/sent"}) {
            try {
                android.content.ContentValues v = new android.content.ContentValues();
                v.put("address", to);
                v.put("body", body);
                v.put("date", System.currentTimeMillis());
                v.put("type", 2);
                v.put("read", 1);
                Uri u = ctx.getContentResolver().insert(Uri.parse(base), v);
                Log.d(TAG, "insertSentSms " + base + " -> " + u);
                if (u != null) return true;
            } catch (Throwable t) {
                Log.e(TAG, "insertSentSms failed " + base, t);
            }
        }
        return false;
    }

    private void confirmDeleteThread(Conversation c) {
        UIHelper.showDoubleConfirmDialog(requireContext(),
                "确认删除？", "确认删除？",
                () -> deleteThread(c));
    }

    private void deleteThread(Conversation c) {
        int rows = 0;
        try {
            rows = deleteAny(requireContext(), "thread_id = ?", new String[]{String.valueOf(c.threadId)});
        } catch (Throwable t) {
            Log.e(TAG, "delete thread failed", t);
        }
        Log.d(TAG, "delete thread " + c.threadId + " rows=" + rows);
        refreshList();
        UIHelper.showCustomDialog(requireContext(),
                getString(rows > 0 ? R.string.dialog_delete_success : R.string.dialog_delete_fail), null, 1500);
    }

    public static Cursor queryFirst(Context ctx, String[] projection, String selection, String[] selArgs, String sortOrder) {
        for (String base : new String[]{URI_HEADER_TCL, URI_HEADER}) {
            Cursor c = null;
            try {
                c = ctx.getContentResolver().query(Uri.parse(base), projection, selection, selArgs, sortOrder);
            } catch (Throwable t) {
                Log.e(TAG, "query failed: " + base, t);
            }
            if (c != null) {
                if (c.getCount() > 0) return c;
                c.close();
            }
        }
        return null;
    }

    public static int deleteAny(Context ctx, String where, String[] args) {
        for (String base : new String[]{URI_HEADER_TCL, URI_HEADER}) {
            try {
                int rows = ctx.getContentResolver().delete(Uri.parse(base), where, args);
                if (rows > 0) return rows;
            } catch (Throwable t) {
                Log.e(TAG, "delete failed: " + base, t);
            }
        }
        return 0;
    }

    private String resolveName(String address) {
        if (address == null || address.isEmpty()) return "";
        Cursor c = null;
        try {
            Uri uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(address));
            c = requireContext().getContentResolver().query(uri, new String[]{ContactsContract.PhoneLookup.DISPLAY_NAME}, null, null, null);
            if (c != null && c.moveToFirst()) {
                String name = c.getString(0);
                if (name != null && !name.isEmpty()) return name;
            }
        } catch (Throwable t) {
            Log.e(TAG, "resolveName failed: " + address, t);
        } finally {
            if (c != null) c.close();
        }
        return address;
    }
}