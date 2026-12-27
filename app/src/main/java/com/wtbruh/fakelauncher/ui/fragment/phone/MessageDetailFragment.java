package com.wtbruh.fakelauncher.ui.fragment.phone;

import android.annotation.SuppressLint;
import android.database.Cursor;
import android.os.Bundle;
import android.util.Log;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.wtbruh.fakelauncher.R;
import com.wtbruh.fakelauncher.ui.fragment.BaseFragment;
import com.wtbruh.fakelauncher.ui.view.MessageAdapter;
import com.wtbruh.fakelauncher.utils.UIHelper;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 短信会话详情（按 HTML 原型）：
 * 标题联系人姓名/号码 + 右上角 序号/总数；每条上方小字「时间 + 收到/发出」，下方大字正文；
 * 长会话上下键滚动；左软键选项：回复短信 / 删除本条 / 删除会话；绿键模拟呼叫。
 */
public class MessageDetailFragment extends BaseFragment {
    private final static String TAG = MessageDetailFragment.class.getSimpleName();

    private static final String ARG_THREAD_ID = "thread_id";
    private static final String ARG_ADDRESS = "address";
    private static final String ARG_NAME = "name";

    private long threadId = -1;
    private String address = "";
    private String name = "";

    RecyclerView listView;
    MessageAdapter adapter;
    List<String> messages = new ArrayList<>();
    List<Long> messageIds = new ArrayList<>();

    public MessageDetailFragment() {
    }

    /**
     * args[0]=类名, args[1]=threadId, args[2]=号码, args[3]=联系人名
     */
    public static MessageDetailFragment newInstance(String[] params) {
        MessageDetailFragment f = new MessageDetailFragment();
        Bundle args = new Bundle();
        if (params != null) {
            if (params.length > 1) args.putString(ARG_THREAD_ID, params[1]);
            if (params.length > 2) args.putString(ARG_ADDRESS, params[2]);
            if (params.length > 3) args.putString(ARG_NAME, params[3]);
        }
        f.setArguments(args);
        return f;
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (getArguments() != null) {
            try {
                threadId = Long.parseLong(getArguments().getString(ARG_THREAD_ID, "-1"));
            } catch (NumberFormatException e) {
                threadId = -1;
            }
            address = getArguments().getString(ARG_ADDRESS, "");
            name = getArguments().getString(ARG_NAME, "");
        }
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {
        rootView = inflater.inflate(R.layout.fragment_message_detail, container, false);
        listView = rootView.findViewById(R.id.message_detail_list);
        listView.setLayoutManager(new LinearLayoutManager(requireContext()));
        listView.setFocusable(false);
        listView.setItemAnimator(null);
        return rootView;
    }

    private String displayTitle() {
        if (name != null && !name.trim().isEmpty() && !name.equals(address)) return name;
        return address == null ? "" : address;
    }

    @Override
    public CharSequence getPageTitle() {
        if (!isAdded()) return null;
        String t = displayTitle();
        if (!t.isEmpty()) return t;
        return getString(R.string.menu_sms);
    }

    @Override
    public CharSequence getPageCount() {
        if (adapter == null || messages.isEmpty()) return "0/0";
        int pos = Math.max(0, Math.min(adapter.getSelectedPosition(), messages.size() - 1));
        return (pos + 1) + "/" + messages.size();
    }

    @Override
    public void onResume() {
        super.onResume();
        reload();
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_MENU || keyCode == KeyEvent.KEYCODE_SOFT_LEFT) {
            showOptionMenu();
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_CALL) {
            callContact();
            return true;
        }
        if (adapter != null) {
            int position = adapter.getSelectedPosition();
            switch (keyCode) {
                case KeyEvent.KEYCODE_DPAD_UP -> {
                    View cur = getSelectedView(position);
                    if (cur != null && cur.getHeight() > listView.getHeight()) {
                        int topOffset = cur.getTop() - listView.getPaddingTop();
                        if (topOffset < 0) {
                            int step = Math.max(40, listView.getHeight() / 2);
                            listView.scrollBy(0, -Math.min(step, -topOffset));
                            return true;
                        }
                    }
                    if (position > 0) {
                        adapter.setSelectedPosition(position - 1);
                        listView.scrollToPosition(position - 1);
                        updateTitle();
                        return true;
                    }
                    return true;
                }
                case KeyEvent.KEYCODE_DPAD_DOWN -> {
                    View cur = getSelectedView(position);
                    if (cur != null && cur.getHeight() > listView.getHeight()) {
                        int bottomGap = cur.getBottom() - (listView.getHeight() - listView.getPaddingBottom());
                        if (bottomGap > 0) {
                            int step = Math.max(40, listView.getHeight() / 2);
                            listView.scrollBy(0, Math.min(step, bottomGap));
                            return true;
                        }
                    }
                    if (position < adapter.getItemCount() - 1) {
                        adapter.setSelectedPosition(position + 1);
                        listView.scrollToPosition(position + 1);
                        updateTitle();
                        return true;
                    }
                    return true;
                }
            }
        }
        return false;
    }

    private void updateTitle() {
        if (!isAdded()) return;
        try {
            requireSubActivity().updateTitleBar();
        } catch (Throwable ignored) {
        }
    }

    private void callContact() {
        if (address == null || address.isEmpty()) return;
        if (UIHelper.dial(requireActivity(), address)) {
            UIHelper.showCallingDialog(requireContext(), displayTitle(), address);
        }
    }

    private View getSelectedView(int position) {
        if (listView.getLayoutManager() instanceof LinearLayoutManager) {
            return ((LinearLayoutManager) listView.getLayoutManager()).findViewByPosition(position);
        }
        return null;
    }

    @SuppressLint("NotifyDataSetChanged")
    private void reload() {
        reload(-1);
    }

    private void reload(int selectIndex) {
        if (!isAdded() || rootView == null) return;
        loadMessages();
        if (messages.isEmpty()) {
            rootView.findViewById(R.id.message_detail_hint).setVisibility(View.VISIBLE);
            listView.setVisibility(View.GONE);
            adapter = null;
            setFooterBar(L_EMPTY, R_DEFAULT);
            updateTitle();
            return;
        }
        rootView.findViewById(R.id.message_detail_hint).setVisibility(View.GONE);
        listView.setVisibility(View.VISIBLE);
        adapter = new MessageAdapter(messages);
        listView.setAdapter(adapter);
        int target = selectIndex >= 0 ? Math.min(selectIndex, messages.size() - 1) : messages.size() - 1;
        target = Math.max(0, target);
        adapter.setSelectedPosition(target);
        listView.scrollToPosition(target);
        setFooterBar(L_OPTION, R_DEFAULT);
        updateTitle();
    }

    private void loadMessages() {
        messages.clear();
        messageIds.clear();
        Cursor cursor = null;
        try {
            cursor = MessageFragment.queryFirst(requireContext(),
                    new String[]{"_id", "body", "date", "type"},
                    "thread_id = ?",
                    new String[]{String.valueOf(threadId)},
                    "date ASC");
            if (cursor != null) {
                SimpleDateFormat fmt = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());
                int idCol = cursor.getColumnIndex("_id");
                int bodyCol = cursor.getColumnIndex("body");
                int dateCol = cursor.getColumnIndex("date");
                int typeCol = cursor.getColumnIndex("type");
                while (cursor.moveToNext()) {
                    long id = idCol >= 0 ? cursor.getLong(idCol) : -1;
                    String body = bodyCol >= 0 && !cursor.isNull(bodyCol) ? cursor.getString(bodyCol) : "";
                    long date = dateCol >= 0 && !cursor.isNull(dateCol) ? cursor.getLong(dateCol) : 0;
                    int type = typeCol >= 0 && !cursor.isNull(typeCol) ? cursor.getInt(typeCol) : 1;
                    boolean sent = type == 2 || type == 4 || type == 5 || type == 6;
                    String head = fmt.format(new Date(date)) + "  " + getString(sent ? R.string.sms_sent : R.string.sms_received);
                    messageIds.add(id);
                    messages.add(head + "\n" + body);
                }
            }
        } catch (Throwable t) {
            Log.e(TAG, "load sms detail failed", t);
        } finally {
            if (cursor != null) cursor.close();
        }
        Log.d(TAG, "thread " + threadId + " message count=" + messages.size());
    }

    private void showOptionMenu() {
        if (adapter == null || messages.isEmpty()) return;
        final int pos = adapter.getSelectedPosition();
        if (pos < 0 || pos >= messageIds.size()) return;
        final long msgId = messageIds.get(pos);
        final String[] selections = {"回复短信", "删除本条", "删除会话"};
        requireSubActivity().showOptionMenu(selections, (keyCode, event, position, tv) -> {
            if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER
                    || keyCode == KeyEvent.KEYCODE_ENTER
                    || keyCode == KeyEvent.KEYCODE_MENU) {
                requireSubActivity().closeOptionMenu();
                if (position == 0) {
                    requireSubActivity().fragmentStarter(SmsComposeFragment.create(address, true));
                } else if (position == 1) {
                    confirmDeleteMessage(pos, msgId);
                } else if (position == 2) {
                    confirmDeleteThread();
                }
            }
            return true;
        });
    }

    private void confirmDeleteMessage(int pos, long msgId) {
        if (messages.size() <= 1) {
            UIHelper.showCustomDialog(requireContext(), "仅剩一条，请删除整个会话", null, 1500);
            return;
        }
        UIHelper.showDoubleConfirmDialog(requireContext(),
                "确认删除？", "确认删除？",
                () -> {
            int rows = 0;
            try {
                rows = MessageFragment.deleteAny(requireContext(), "_id = ?",
                        new String[]{String.valueOf(msgId)});
            } catch (Throwable t) {
                Log.e(TAG, "delete message failed", t);
            }
            reload(pos);
            UIHelper.showCustomDialog(requireContext(),
                    getString(rows > 0 ? R.string.dialog_delete_success : R.string.dialog_delete_fail), null, 1500);
        });
    }

    private void confirmDeleteThread() {
        UIHelper.showDoubleConfirmDialog(requireContext(),
                "确认删除？", "确认删除？",
                () -> {
                    int rows = 0;
                    try {
                        rows = MessageFragment.deleteAny(requireContext(), "thread_id = ?",
                                new String[]{String.valueOf(threadId)});
                    } catch (Throwable t) {
                        Log.e(TAG, "delete thread failed", t);
                    }
                    requireSubActivity().onBackPressed();
                    UIHelper.showCustomDialog(requireContext(),
                            getString(rows > 0 ? R.string.dialog_delete_success : R.string.dialog_delete_fail), null, 1500);
                });
    }
}