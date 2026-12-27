package com.wtbruh.fakelauncher.ui.fragment.phone;

import android.Manifest;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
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

import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.wtbruh.fakelauncher.R;
import com.wtbruh.fakelauncher.ui.fragment.BaseFragment;
import com.wtbruh.fakelauncher.ui.view.TwoLineAdapter;
import com.wtbruh.fakelauncher.utils.PhoneUiMemory;
import com.wtbruh.fakelauncher.utils.PrivilegeProvider;
import com.wtbruh.fakelauncher.utils.UIHelper;

import java.util.ArrayList;
import java.util.List;

/**
 * 联系人列表（按 HTML 原型）：
 * 标题「联系人」+ 右上角 序号/总数；两行 姓名/号码，选中整行蓝底；
 * 上下键循环选择；中键查看详情（不直接拨）；绿键直接呼叫光标停留项；
 * 左软键（MENU）选项：新建联系人 / 呼叫 / 查看详情 / 删除；右软键返回。
 */
public class ContactsFragment extends BaseFragment {

    private final static String TAG = ContactsFragment.class.getSimpleName();
    public final static String KEY_CURSOR_CONTACT = "contacts_cursor_contact";
    private final static String KEY_CURSOR_INDEX = "contacts_cursor_index";
    private final static String KEY_CURSOR_OFFSET = "contacts_cursor_offset";

    RecyclerView contactsView;
    TwoLineAdapter adapter;
    List<ContactItem> contacts = new ArrayList<>();
    List<TwoLineAdapter.Item> displayList = new ArrayList<>();
    private boolean loaded = false;

    public static class ContactItem {
        public long id;
        public String name;
        public String number;

        public ContactItem(long id, String name, String number) {
            this.id = id;
            this.name = name == null ? "" : name;
            this.number = number == null ? "" : number;
        }

        public String display() {
            return number.isEmpty() ? name : name + "  " + number;
        }
    }

    public ContactsFragment() {
    }

    /**
     * 从主界面/九宫格新进入联系人时清空上次光标和滚动记忆，保证第一次进去停在最上面。
     * 进入详情/选项再返回时仍走页面自己的光标与偏移恢复，不受影响。
     */
    public static void resetEntryMemory() {
        PhoneUiMemory.remove(KEY_CURSOR_CONTACT);
        PhoneUiMemory.remove(KEY_CURSOR_INDEX);
        PhoneUiMemory.remove(KEY_CURSOR_OFFSET);
    }

    /** 重命名成功后把光标定位到改名后的联系人，并按新排序重新定位列表 */
    public static void rememberRenamedContact(long contactId, String number) {
        PhoneUiMemory.putString(KEY_CURSOR_CONTACT, contactId + "|" + (number == null ? "" : number));
        PhoneUiMemory.remove(KEY_CURSOR_INDEX);
        PhoneUiMemory.remove(KEY_CURSOR_OFFSET);
    }

    public static ContactsFragment newInstance() {
        return new ContactsFragment();
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {
        rootView = inflater.inflate(R.layout.fragment_contacts, container, false);
        contactsView = rootView.findViewById(R.id.contacts);
        contactsView.setLayoutManager(new LinearLayoutManager(requireContext()));
        contactsView.setFocusable(false);
        contactsView.setItemAnimator(null);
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
        return getString(R.string.menu_contact);
    }

    @Override
    public CharSequence getPageCount() {
        if (!loaded) return null;
        if (adapter == null || contacts.isEmpty()) return "0/0";
        int pos = Math.max(0, Math.min(adapter.getSelectedPosition(), contacts.size() - 1));
        return (pos + 1) + "/" + contacts.size();
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_MENU || keyCode == KeyEvent.KEYCODE_SOFT_LEFT) {
            if (adapter == null || contacts.isEmpty()) {
                newContact();
                return true;
            }
            rememberSelection();
            showOptionMenu();
            return true;
        }
        if (adapter != null && !contacts.isEmpty()) {
            int position = adapter.getSelectedPosition();
            int n = contacts.size();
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
                    openDetail(getSelectedItem());
                    return true;
                }
                case KeyEvent.KEYCODE_CALL -> {
                    callContact(getSelectedItem());
                    return true;
                }
            }
        }
        return false;
    }

    private void moveSelection(int newPos) {
        contactsView.scrollToPosition(newPos);
        adapter.setSelectedPosition(newPos);
        rememberSelection();
        updateTitle();
    }

    private static String contactKey(ContactItem item) {
        return item.id + "|" + item.number;
    }

    private void buildDisplayList() {
        displayList.clear();
        for (ContactItem item : contacts) {
            displayList.add(new TwoLineAdapter.Item(item.name, item.number));
        }
    }

    private void refreshList() {
        if (!isAdded() || rootView == null) return;
        loaded = true;
        if (!PrivilegeProvider.checkPermission(requireContext(), Manifest.permission.READ_CONTACTS)) {
            showEmpty();
            return;
        }
        contacts = getContactList();
        if (contacts.isEmpty()) {
            showEmpty();
            return;
        }
        rootView.findViewById(R.id.contacts_textHint).setVisibility(View.GONE);
        contactsView.setVisibility(View.VISIBLE);
        buildDisplayList();
        adapter = new TwoLineAdapter(displayList);
        contactsView.setAdapter(adapter);
        int sel = resolveSelection();
        adapter.setSelectedPosition(sel);
        if (!PhoneUiMemory.restoreSelectedOffset(contactsView, KEY_CURSOR_OFFSET, sel)) {
            contactsView.scrollToPosition(sel);
        }
        rememberSelection();
        setFooterBar(L_OPTION, R_DEFAULT);
        updateTitle();
        contactsView.post(() -> PhoneUiMemory.restoreSelectedOffset(contactsView, KEY_CURSOR_OFFSET, sel));
    }

    private void showEmpty() {
        rootView.findViewById(R.id.contacts_textHint).setVisibility(View.VISIBLE);
        contactsView.setVisibility(View.GONE);
        adapter = null;
        setFooterBar(new String[]{LEFT_BTN, "新建"}, R_DEFAULT);
        updateTitle();
    }

    private int resolveSelection() {
        String saved = PhoneUiMemory.getString(KEY_CURSOR_CONTACT, null);
        if (saved != null) {
            for (int i = 0; i < contacts.size(); i++) {
                if (saved.equals(contactKey(contacts.get(i)))) return i;
            }
        }
        int savedIndex = PhoneUiMemory.getInt(KEY_CURSOR_INDEX, -1);
        if (savedIndex >= 0 && savedIndex < contacts.size()) return savedIndex;
        return 0;
    }

    private void rememberSelection() {
        if (adapter == null || contacts.isEmpty()) return;
        int pos = adapter.getSelectedPosition();
        if (pos < 0 || pos >= contacts.size()) return;
        PhoneUiMemory.putInt(KEY_CURSOR_INDEX, pos);
        PhoneUiMemory.putString(KEY_CURSOR_CONTACT, contactKey(contacts.get(pos)));
        if (contactsView != null) {
            PhoneUiMemory.saveSelectedOffset(contactsView, KEY_CURSOR_OFFSET, pos);
        }
    }

    private void updateTitle() {
        if (!isAdded()) return;
        try {
            requireSubActivity().updateTitleBar();
        } catch (Throwable ignored) {
        }
    }

    @Nullable
    private ContactItem getSelectedItem() {
        if (adapter == null) return null;
        int pos = adapter.getSelectedPosition();
        if (pos < 0 || pos >= contacts.size()) return null;
        return contacts.get(pos);
    }

    private void openDetail(ContactItem item) {
        if (item == null) return;
        requireSubActivity().fragmentStarter(
                ContactDetailFragment.create(item.id, item.name, item.number));
    }

    private void callContact(ContactItem item) {
        if (item == null || item.number.isEmpty()) return;
        Log.d(TAG, "simulated call: " + item.name + " " + item.number);
        if (UIHelper.dial(requireActivity(), item.number)) {
            UIHelper.showCallingDialog(requireContext(), item.name, item.number);
        }
    }

    private void showOptionMenu() {
        final ContactItem item = getSelectedItem();
        final boolean has = item != null;
        final String[] selections = has
                ? new String[]{"新建联系人", "呼叫", "重命名", "查看详情", "删除"}
                : new String[]{"新建联系人"};
        requireSubActivity().showOptionMenu(selections, (keyCode, event, position, tv) -> {
            if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER
                    || keyCode == KeyEvent.KEYCODE_ENTER
                    || keyCode == KeyEvent.KEYCODE_MENU) {
                requireSubActivity().closeOptionMenu();
                if (has) {
                    switch (position) {
                        case 0 -> newContact();
                        case 1 -> callContact(item);
                        case 2 -> renameContact(item);
                        case 3 -> openDetail(item);
                        case 4 -> confirmDelete(item);
                    }
                } else if (position == 0) {
                    newContact();
                }
            }
            return true;
        });
    }

    private void newContact() {
        requireSubActivity().fragmentStarter(ContactEditFragment.create(0, "", ""));
    }

    private void renameContact(ContactItem item) {
        if (item == null || item.id <= 0) return;
        requireSubActivity().fragmentStarter(
                ContactEditFragment.createRename(item.id, item.name, item.number));
    }

    private void confirmDelete(ContactItem item) {
        UIHelper.showDoubleConfirmDialog(requireContext(),
                "确认删除？", "确认删除？",
                () -> deleteContact(item));
    }

    private void deleteContact(ContactItem item) {
        int rows = 0;
        try {
            rows = requireContext().getContentResolver().delete(
                    ContactsContract.RawContacts.CONTENT_URI,
                    ContactsContract.RawContacts.CONTACT_ID + " = ?",
                    new String[]{String.valueOf(item.id)});
            Log.d(TAG, "delete contact " + item.name + " rows=" + rows);
        } catch (Throwable t) {
            Log.e(TAG, "delete contact failed", t);
        }
        refreshList();
        UIHelper.showCustomDialog(requireContext(),
                getString(rows > 0 ? R.string.dialog_delete_success : R.string.dialog_delete_fail), null, 1500);
    }

    private List<ContactItem> getContactList() {
        List<ContactItem> list = new ArrayList<>();
        Cursor cursor = null;
        try {
            cursor = requireContext().getContentResolver().query(
                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    new String[]{
                            ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                            ContactsContract.CommonDataKinds.Phone.NUMBER
                    },
                    null,
                    null,
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC");
        } catch (Throwable t) {
            Log.e(TAG, "query contacts failed", t);
        }
        if (cursor == null) return list;
        try {
            int idCol = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID);
            int nameCol = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME);
            int numCol = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER);
            while (cursor.moveToNext()) {
                long id = idCol >= 0 ? cursor.getLong(idCol) : -1;
                String name = nameCol >= 0 ? cursor.getString(nameCol) : "";
                String number = numCol >= 0 ? cursor.getString(numCol) : "";
                if (number == null) number = "";
                number = number.replace(" ", "");
                if (name == null || name.trim().isEmpty()) name = number;
                list.add(new ContactItem(id, name, number));
            }
        } finally {
            cursor.close();
        }
        Log.d(TAG, "contact list size=" + list.size());
        return list;
    }

    // ================= 联系人写入/更新（供新建/编辑页复用） =================

    public static long createContact(Context ctx, String name, String number) {
        try {
            ContentResolver cr = ctx.getContentResolver();
            ContentValues rc = new ContentValues();
            rc.put(ContactsContract.RawContacts.ACCOUNT_TYPE, (String) null);
            rc.put(ContactsContract.RawContacts.ACCOUNT_NAME, (String) null);
            Uri rawUri = cr.insert(ContactsContract.RawContacts.CONTENT_URI, rc);
            if (rawUri == null) return -1;
            long rawId = ContentUris.parseId(rawUri);

            ContentValues nm = new ContentValues();
            nm.put(ContactsContract.Data.RAW_CONTACT_ID, rawId);
            nm.put(ContactsContract.Data.MIMETYPE,
                    ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE);
            nm.put(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, name);
            nm.put(ContactsContract.CommonDataKinds.StructuredName.GIVEN_NAME, name);
            cr.insert(ContactsContract.Data.CONTENT_URI, nm);

            ContentValues ph = new ContentValues();
            ph.put(ContactsContract.Data.RAW_CONTACT_ID, rawId);
            ph.put(ContactsContract.Data.MIMETYPE,
                    ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE);
            ph.put(ContactsContract.CommonDataKinds.Phone.NUMBER, number);
            cr.insert(ContactsContract.Data.CONTENT_URI, ph);

            long contactId = rawId;
            Cursor c = null;
            try {
                c = cr.query(ContactsContract.RawContacts.CONTENT_URI,
                        new String[]{ContactsContract.RawContacts.CONTACT_ID},
                        ContactsContract.RawContacts._ID + " = ?",
                        new String[]{String.valueOf(rawId)}, null);
                if (c != null && c.moveToFirst()) contactId = c.getLong(0);
            } catch (Throwable ignored) {
            } finally {
                if (c != null) c.close();
            }
            return contactId;
        } catch (Throwable t) {
            Log.e(TAG, "createContact failed", t);
            return -1;
        }
    }

    public static boolean updateContact(Context ctx, long contactId, String name, String number) {
        try {
            ContentResolver cr = ctx.getContentResolver();
            List<Long> rawIds = new ArrayList<>();
            Cursor c = null;
            try {
                c = cr.query(ContactsContract.RawContacts.CONTENT_URI,
                        new String[]{ContactsContract.RawContacts._ID},
                        ContactsContract.RawContacts.CONTACT_ID + " = ?",
                        new String[]{String.valueOf(contactId)}, null);
                if (c != null) {
                    while (c.moveToNext()) rawIds.add(c.getLong(0));
                }
            } finally {
                if (c != null) c.close();
            }
            if (rawIds.isEmpty()) return false;

            for (long rawId : rawIds) {
                ContentValues nm = new ContentValues();
                nm.put(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, name);
                nm.put(ContactsContract.CommonDataKinds.StructuredName.GIVEN_NAME, name);
                int rows = cr.update(ContactsContract.Data.CONTENT_URI, nm,
                        ContactsContract.Data.RAW_CONTACT_ID + " = ? AND " + ContactsContract.Data.MIMETYPE + " = ?",
                        new String[]{String.valueOf(rawId),
                                ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE});
                if (rows == 0) {
                    ContentValues ins = new ContentValues();
                    ins.put(ContactsContract.Data.RAW_CONTACT_ID, rawId);
                    ins.put(ContactsContract.Data.MIMETYPE,
                            ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE);
                    ins.put(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, name);
                    ins.put(ContactsContract.CommonDataKinds.StructuredName.GIVEN_NAME, name);
                    cr.insert(ContactsContract.Data.CONTENT_URI, ins);
                }
            }
            long primaryRaw = rawIds.get(0);
            ContentValues ph = new ContentValues();
            ph.put(ContactsContract.CommonDataKinds.Phone.NUMBER, number);
            int rows = cr.update(ContactsContract.Data.CONTENT_URI, ph,
                    ContactsContract.Data.RAW_CONTACT_ID + " = ? AND " + ContactsContract.Data.MIMETYPE + " = ?",
                    new String[]{String.valueOf(primaryRaw),
                            ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE});
            if (rows == 0) {
                ContentValues ins = new ContentValues();
                ins.put(ContactsContract.Data.RAW_CONTACT_ID, primaryRaw);
                ins.put(ContactsContract.Data.MIMETYPE,
                        ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE);
                ins.put(ContactsContract.CommonDataKinds.Phone.NUMBER, number);
                cr.insert(ContactsContract.Data.CONTENT_URI, ins);
            }
            return true;
        } catch (Throwable t) {
            Log.e(TAG, "updateContact failed", t);
            return false;
        }
    }

    @Nullable
    public static ContactItem queryContactById(Context ctx, long contactId) {
        Cursor cursor = null;
        try {
            cursor = ctx.getContentResolver().query(
                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    new String[]{
                            ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                            ContactsContract.CommonDataKinds.Phone.NUMBER
                    },
                    ContactsContract.CommonDataKinds.Phone.CONTACT_ID + " = ?",
                    new String[]{String.valueOf(contactId)},
                    null);
            if (cursor != null && cursor.moveToFirst()) {
                String name = cursor.getString(1);
                String number = cursor.getString(2);
                if (number == null) number = "";
                number = number.replace(" ", "");
                if (name == null || name.trim().isEmpty()) name = number;
                return new ContactItem(contactId, name, number);
            }
        } catch (Throwable t) {
            Log.e(TAG, "queryContactById failed", t);
        } finally {
            if (cursor != null) cursor.close();
        }
        return null;
    }
}