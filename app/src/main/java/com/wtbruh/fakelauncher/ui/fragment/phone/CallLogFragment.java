package com.wtbruh.fakelauncher.ui.fragment.phone;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.DialogInterface;
import android.database.Cursor;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.CallLog;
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
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 通话记录（功能机风格）：
 * 最近通话按时间倒序，第一行姓名（或号码），第二行「呼入/呼出/未接 + 时间」。
 * 上下键选择；确定键直接回拨；选项键（MENU）→ 拨号 / 删除 / 清空全部。
 */
public class CallLogFragment extends BaseFragment {

    private final static String TAG = CallLogFragment.class.getSimpleName();
    private final static int MAX_ITEMS = 200;
    private final static String KEY_CURSOR_CALL = "calllog_cursor_id";
    private final static String KEY_CURSOR_INDEX = "calllog_cursor_index";
    private final static String KEY_CURSOR_OFFSET = "calllog_cursor_offset";

    RecyclerView listView;
    TwoLineAdapter adapter;
    List<CallItem> calls = new ArrayList<>();
    List<TwoLineAdapter.Item> displayList = new ArrayList<>();
    private long resumedAt = 0;

    public static class CallItem {
        public long id;
        public String number = "";
        public String name = "";
        public long contactId = 0;
        public boolean isContact = false;
        public int type;
        public long date;
        public long duration;

        public String title() {
            if (name != null && !name.trim().isEmpty()) return name.trim();
            if (number != null && !number.trim().isEmpty()) return number.trim();
            return "未知号码";
        }
    }

    public CallLogFragment() {
    }

    /**
     * 从主界面/九宫格新进入通话记录时清空上次光标和滚动记忆，保证第一次进去停在最上面。
     * 进入选项/新建联系人再返回时仍走页面自己的光标与偏移恢复，不受影响。
     */
    public static void resetEntryMemory() {
        PhoneUiMemory.remove(KEY_CURSOR_CALL);
        PhoneUiMemory.remove(KEY_CURSOR_INDEX);
        PhoneUiMemory.remove(KEY_CURSOR_OFFSET);
    }

    public static CallLogFragment newInstance() {
        return new CallLogFragment();
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {
        rootView = inflater.inflate(R.layout.fragment_calllog, container, false);
        listView = rootView.findViewById(R.id.calllog_list);
        listView.setLayoutManager(new LinearLayoutManager(requireContext()));
        listView.setFocusable(false);
        listView.setItemAnimator(null);
        return rootView;
    }

    @Override
    public void onResume() {
        super.onResume();
        resumedAt = SystemClock.uptimeMillis();
        setFooterBar(L_OPTION, R_DEFAULT);
        refreshList();
    }

    @Override
    public void onPause() {
        rememberSelection();
        super.onPause();
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (adapter != null) {
            int position = adapter.getSelectedPosition();
            switch (keyCode) {
                case KeyEvent.KEYCODE_DPAD_UP -> {
                    if (position > 0) {
                        listView.scrollToPosition(position - 1);
                        adapter.setSelectedPosition(position - 1);
                        rememberSelection();
                        return true;
                    }
                }
                case KeyEvent.KEYCODE_DPAD_DOWN -> {
                    if (position < adapter.getItemCount() - 1) {
                        listView.scrollToPosition(position + 1);
                        adapter.setSelectedPosition(position + 1);
                        rememberSelection();
                        return true;
                    }
                }
                case KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_CALL -> {
                    // 刚进入通话记录的瞬间，吞掉从主菜单带过来的确认键，避免误回拨
                    if (SystemClock.uptimeMillis() - resumedAt < 700) return true;
                    call(getSelectedItem());
                    return true;
                }
                case KeyEvent.KEYCODE_MENU -> {
                    rememberSelection();
                    showOptionMenu();
                    return true;
                }
            }
        }
        return false;
    }

    private CallItem getSelectedItem() {
        if (adapter == null) return null;
        int pos = adapter.getSelectedPosition();
        if (pos < 0 || pos >= calls.size()) return null;
        return calls.get(pos);
    }

    @SuppressLint("NotifyDataSetChanged")
    private void refreshList() {
        if (!PrivilegeProvider.checkPermission(requireContext(), Manifest.permission.READ_CALL_LOG)) {
            PrivilegeProvider.requestPermission(requireActivity(), Manifest.permission.READ_CALL_LOG);
            showEmpty(getString(R.string.calllog_no_permission));
            return;
        }
        calls = loadCalls();
        if (calls.isEmpty()) {
            showEmpty(getString(R.string.calllog_empty));
            return;
        }
        buildDisplayList();
        rootView.findViewById(R.id.calllog_textHint).setVisibility(View.GONE);
        listView.setVisibility(View.VISIBLE);
        adapter = new TwoLineAdapter(displayList);
        listView.setAdapter(adapter);
        int sel = resolveSelection();
        adapter.setSelectedPosition(sel);
        if (!PhoneUiMemory.restoreSelectedOffset(listView, KEY_CURSOR_OFFSET, sel)) {
            listView.scrollToPosition(sel);
        }
        rememberSelection();
        listView.post(() -> PhoneUiMemory.restoreSelectedOffset(listView, KEY_CURSOR_OFFSET, sel));
    }

    private int resolveSelection() {
        String saved = PhoneUiMemory.getString(KEY_CURSOR_CALL, null);
        if (saved != null) {
            for (int i = 0; i < calls.size(); i++) {
                if (saved.equals(String.valueOf(calls.get(i).id))) return i;
            }
        }
        int savedIndex = PhoneUiMemory.getInt(KEY_CURSOR_INDEX, -1);
        if (savedIndex >= 0 && savedIndex < calls.size()) return savedIndex;
        return 0;
    }

    private void rememberSelection() {
        if (adapter == null) return;
        int pos = adapter.getSelectedPosition();
        if (pos < 0 || pos >= calls.size()) return;
        PhoneUiMemory.putInt(KEY_CURSOR_INDEX, pos);
        PhoneUiMemory.putString(KEY_CURSOR_CALL, String.valueOf(calls.get(pos).id));
        if (listView != null) {
            PhoneUiMemory.saveSelectedOffset(listView, KEY_CURSOR_OFFSET, pos);
        }
    }

    private void showEmpty(String hint) {
        View hintView = rootView.findViewById(R.id.calllog_textHint);
        if (hintView instanceof android.widget.TextView) ((android.widget.TextView) hintView).setText(hint);
        hintView.setVisibility(View.VISIBLE);
        listView.setVisibility(View.GONE);
        adapter = null;
        setFooterBar(L_EMPTY, R_DEFAULT);
    }

    private void buildDisplayList() {
        displayList.clear();
        SimpleDateFormat timeFmt = new SimpleDateFormat("HH:mm", Locale.getDefault());
        SimpleDateFormat dateFmt = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());
        Calendar today = Calendar.getInstance();
        for (CallItem c : calls) {
            Calendar cal = Calendar.getInstance();
            cal.setTimeInMillis(c.date);
            boolean sameDay = today.get(Calendar.YEAR) == cal.get(Calendar.YEAR)
                    && today.get(Calendar.DAY_OF_YEAR) == cal.get(Calendar.DAY_OF_YEAR);
            String time = sameDay ? "今天 " + timeFmt.format(new Date(c.date)) : dateFmt.format(new Date(c.date));
            String sub = typeText(c.type) + "  " + time;
            displayList.add(new TwoLineAdapter.Item(c.title(), sub));
        }
    }

    private String typeText(int type) {
        return switch (type) {
            case CallLog.Calls.INCOMING_TYPE -> getString(R.string.calllog_incoming);
            case CallLog.Calls.OUTGOING_TYPE -> getString(R.string.calllog_outgoing);
            case CallLog.Calls.MISSED_TYPE -> getString(R.string.calllog_missed);
            case CallLog.Calls.REJECTED_TYPE -> getString(R.string.calllog_rejected);
            case CallLog.Calls.BLOCKED_TYPE -> getString(R.string.calllog_blocked);
            case CallLog.Calls.VOICEMAIL_TYPE -> getString(R.string.calllog_voicemail);
            default -> getString(R.string.calllog_unknown_type);
        };
    }

    private void call(CallItem item) {
        if (item == null || item.number == null || item.number.trim().isEmpty()) return;
        Log.d(TAG, "call from call log: " + item.title() + " " + item.number);
        boolean ok = UIHelper.dial(requireActivity(), item.number.trim());
        if (ok) UIHelper.showCallingDialog(requireContext(), item.title(), item.number);
    }

    private void showOptionMenu() {
        final CallItem item = getSelectedItem();
        if (item == null) return;
        final int ACTION_CALL = 0, ACTION_ADD_CONTACT = 1, ACTION_RENAME = 2, ACTION_DELETE = 3, ACTION_DELETE_ALL = 4;
        List<String> labelList = new ArrayList<>();
        List<Integer> actionList = new ArrayList<>();
        labelList.add(getString(R.string.option_call));
        actionList.add(ACTION_CALL);
        if (item.isContact && item.contactId > 0) {
            labelList.add("重命名");
            actionList.add(ACTION_RENAME);
        } else if (!item.isContact && item.number != null && !item.number.trim().isEmpty()) {
            labelList.add(getString(R.string.option_add_contact));
            actionList.add(ACTION_ADD_CONTACT);
        }
        labelList.add(getString(R.string.option_delete));
        actionList.add(ACTION_DELETE);
        labelList.add(getString(R.string.option_delete_all));
        actionList.add(ACTION_DELETE_ALL);
        final String[] selections = labelList.toArray(new String[0]);
        final int[] actions = new int[actionList.size()];
        for (int i = 0; i < actions.length; i++) actions[i] = actionList.get(i);
        requireSubActivity().showOptionMenu(selections, (keyCode, event, position, tv) -> {
            if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) {
                requireSubActivity().closeOptionMenu();
                if (position < 0 || position >= actions.length) return true;
                switch (actions[position]) {
                    case ACTION_CALL -> call(item);
                    case ACTION_ADD_CONTACT -> addAsContact(item);
                    case ACTION_RENAME -> renameContact(item);
                    case ACTION_DELETE -> confirm("确认删除？", "确认删除？", () -> deleteOne(item));
                    case ACTION_DELETE_ALL -> confirm("确认删除？", "确认删除？", this::deleteAll);
                }
            }
            return true;
        });
    }

    private void renameContact(CallItem item) {
        if (item == null || item.contactId <= 0) return;
        requireSubActivity().fragmentStarter(
                ContactEditFragment.createRename(item.contactId, item.name, item.number));
    }

    /** 打开新建联系人页：号码预填当前通话号码，姓名留空由用户输入 */
    private void addAsContact(CallItem item) {
        if (item == null || item.number == null || item.number.trim().isEmpty()) return;
        requireSubActivity().fragmentStarter(
                ContactEditFragment.create(0, "", item.number.trim()));
    }

    private void confirm(String message, String secondMessage, Runnable onConfirm) {
        UIHelper.showDoubleConfirmDialog(requireContext(), message, secondMessage, onConfirm);
    }

    private void deleteOne(CallItem item) {
        int rows = 0;
        try {
            rows = requireContext().getContentResolver().delete(
                    CallLog.Calls.CONTENT_URI,
                    CallLog.Calls._ID + " = ?",
                    new String[]{String.valueOf(item.id)});
        } catch (Throwable t) {
            Log.e(TAG, "delete call log failed", t);
        }
        UIHelper.showCustomDialog(requireContext(), rows > 0 ? R.string.dialog_delete_success : R.string.dialog_delete_fail, null);
        refreshList();
    }

    private void deleteAll() {
        int rows = 0;
        try {
            rows = requireContext().getContentResolver().delete(CallLog.Calls.CONTENT_URI, null, null);
        } catch (Throwable t) {
            Log.e(TAG, "clear call log failed", t);
        }
        UIHelper.showCustomDialog(requireContext(), rows > 0 ? R.string.dialog_delete_success : R.string.dialog_delete_fail, null);
        refreshList();
    }

    private List<CallItem> loadCalls() {
        List<CallItem> list = new ArrayList<>();
        Cursor cursor = null;
        try {
            cursor = requireContext().getContentResolver().query(
                    CallLog.Calls.CONTENT_URI,
                    new String[]{
                            CallLog.Calls._ID,
                            CallLog.Calls.NUMBER,
                            CallLog.Calls.CACHED_NAME,
                            CallLog.Calls.TYPE,
                            CallLog.Calls.DATE,
                            CallLog.Calls.DURATION
                    },
                    null, null,
                    CallLog.Calls.DATE + " DESC");
        } catch (Throwable t) {
            Log.e(TAG, "query call log failed", t);
        }
        if (cursor == null) return list;
        try {
            int idCol = cursor.getColumnIndex(CallLog.Calls._ID);
            int numCol = cursor.getColumnIndex(CallLog.Calls.NUMBER);
            int nameCol = cursor.getColumnIndex(CallLog.Calls.CACHED_NAME);
            int typeCol = cursor.getColumnIndex(CallLog.Calls.TYPE);
            int dateCol = cursor.getColumnIndex(CallLog.Calls.DATE);
            int durCol = cursor.getColumnIndex(CallLog.Calls.DURATION);
            while (cursor.moveToNext() && list.size() < MAX_ITEMS) {
                CallItem c = new CallItem();
                c.id = idCol >= 0 ? cursor.getLong(idCol) : -1;
                c.number = numCol >= 0 && !cursor.isNull(numCol) ? cursor.getString(numCol) : "";
                c.name = nameCol >= 0 && !cursor.isNull(nameCol) ? cursor.getString(nameCol) : "";
                c.type = typeCol >= 0 ? cursor.getInt(typeCol) : 0;
                c.date = dateCol >= 0 && !cursor.isNull(dateCol) ? cursor.getLong(dateCol) : 0;
                c.duration = durCol >= 0 && !cursor.isNull(durCol) ? cursor.getLong(durCol) : 0;
                list.add(c);
            }
        } finally {
            cursor.close();
        }
        applyContactMarks(list);
        Log.d(TAG, "call log size=" + list.size());
        return list;
    }

    /** 从系统联系人表反查每个通话号码，补全姓名和“联系人”标记（不依赖可能为空的 CACHED_NAME） */
    private void applyContactMarks(List<CallItem> list) {
        if (list.isEmpty()) return;
        java.util.Map<String, ContactsFragment.ContactItem> map = new java.util.HashMap<>();
        Cursor c = null;
        try {
            c = requireContext().getContentResolver().query(
                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    new String[]{
                            ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                            ContactsContract.CommonDataKinds.Phone.NUMBER
                    },
                    null, null, null);
        } catch (Throwable t) {
            Log.e(TAG, "query contacts for call log failed", t);
        }
        if (c != null) {
            try {
                int idCol = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID);
                int nameCol = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME);
                int numCol = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER);
                while (c.moveToNext()) {
                    String raw = numCol >= 0 && !c.isNull(numCol) ? c.getString(numCol) : "";
                    String name = nameCol >= 0 && !c.isNull(nameCol) ? c.getString(nameCol) : "";
                    long id = idCol >= 0 ? c.getLong(idCol) : 0;
                    String key = normalizeNumber(raw);
                    if (!key.isEmpty() && name != null && !name.trim().isEmpty()) {
                        map.put(key, new ContactsFragment.ContactItem(id, name.trim(), raw == null ? "" : raw.replace(" ", "")));
                    }
                }
            } finally {
                c.close();
            }
        }
        for (CallItem item : list) {
            ContactsFragment.ContactItem hit = map.get(normalizeNumber(item.number));
            if (hit == null && normalizeNumber(item.number).length() >= 7) {
                // 兜底：部分号码带国家码/分机差异，按后 7 位匹配一次
                String tail = normalizeNumber(item.number);
                tail = tail.substring(Math.max(0, tail.length() - 7));
                for (java.util.Map.Entry<String, ContactsFragment.ContactItem> e : map.entrySet()) {
                    if (e.getKey().endsWith(tail)) { hit = e.getValue(); break; }
                }
            }
            if (hit != null) {
                item.isContact = true;
                item.contactId = hit.id;
                item.name = hit.name;
            } else if (item.name != null && !item.name.trim().isEmpty()) {
                // 系统 cached_name 命中但联系人表未读到时也按联系人处理
                item.isContact = true;
            }
        }
    }

    /** 号码归一化：去空格/横线/括号，去掉 +86 / 86 / 0086 前缀，便于同联系人匹配 */
    private static String normalizeNumber(String raw) {
        if (raw == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < raw.length(); i++) {
            char ch = raw.charAt(i);
            if (ch >= '0' && ch <= '9') sb.append(ch);
        }
        String s = sb.toString();
        if (s.startsWith("0086") && s.length() > 11) s = s.substring(4);
        else if (s.startsWith("86") && s.length() > 11) s = s.substring(2);
        return s;
    }
}