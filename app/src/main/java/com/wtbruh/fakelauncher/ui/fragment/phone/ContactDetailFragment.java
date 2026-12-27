package com.wtbruh.fakelauncher.ui.fragment.phone;

import android.os.Bundle;
import android.provider.ContactsContract;
import android.util.Log;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.wtbruh.fakelauncher.R;
import com.wtbruh.fakelauncher.ui.fragment.BaseFragment;
import com.wtbruh.fakelauncher.utils.UIHelper;

/**
 * 联系人详情（按 HTML 原型）：
 * 居中大字姓名 + 号码 + 底部提示；中键或绿键拨打；左软键选项：呼叫/发短信/编辑/删除；右软键返回。
 */
public class ContactDetailFragment extends BaseFragment {
    private static final String ARG_ID = "contact_id";
    private static final String ARG_NAME = "name";
    private static final String ARG_NUMBER = "number";
    private static final String TAG = ContactDetailFragment.class.getSimpleName();

    private long contactId = 0;
    private String name = "";
    private String number = "";

    public ContactDetailFragment() {
    }

    public static ContactDetailFragment create(long contactId, String name, String number) {
        ContactDetailFragment fragment = new ContactDetailFragment();
        Bundle args = new Bundle();
        args.putLong(ARG_ID, contactId);
        args.putString(ARG_NAME, name);
        args.putString(ARG_NUMBER, number);
        fragment.setArguments(args);
        return fragment;
    }

    /**
     * 兼容 SubActivity 反射（args[0]=类名, args[1]=姓名, args[2]=号码, args[3]=contact_id）
     */
    public static ContactDetailFragment newInstance(String[] params) {
        ContactDetailFragment fragment = new ContactDetailFragment();
        Bundle args = new Bundle();
        if (params != null) {
            if (params.length > 1) args.putString(ARG_NAME, params[1]);
            if (params.length > 2) args.putString(ARG_NUMBER, params[2]);
            if (params.length > 3) {
                try {
                    args.putLong(ARG_ID, Long.parseLong(params[3]));
                } catch (Throwable ignored) {
                }
            }
        }
        fragment.setArguments(args);
        return fragment;
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (getArguments() != null) {
            contactId = getArguments().getLong(ARG_ID, 0);
            name = getArguments().getString(ARG_NAME, "");
            number = getArguments().getString(ARG_NUMBER, "");
        }
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {
        rootView = inflater.inflate(R.layout.fragment_contacts_detail, container, false);
        refreshView();
        setFooterBar(L_OPTION, R_DEFAULT);
        return rootView;
    }

    @Override
    public void onResume() {
        super.onResume();
        if (contactId > 0) {
            ContactsFragment.ContactItem item = ContactsFragment.queryContactById(requireContext(), contactId);
            if (item != null) {
                name = item.name;
                number = item.number;
            }
        }
        refreshView();
    }

    private void refreshView() {
        if (rootView == null) return;
        TextView nameTv = rootView.findViewById(R.id.contact_detail_name);
        TextView numberTv = rootView.findViewById(R.id.contact_detail_number);
        nameTv.setText(name);
        numberTv.setText(number);
        if (isAdded()) {
            try {
                requireSubActivity().updateTitleBar();
            } catch (Throwable ignored) {
            }
        }
    }

    @Override
    public CharSequence getPageTitle() {
        if (!isAdded()) return null;
        if (name != null && !name.trim().isEmpty()) return name;
        return getString(R.string.menu_contact);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_MENU || keyCode == KeyEvent.KEYCODE_SOFT_LEFT) {
            showOptionMenu();
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_DPAD_CENTER
                || keyCode == KeyEvent.KEYCODE_CALL) {
            call();
            return true;
        }
        return false;
    }

    private void call() {
        if (number == null || number.isEmpty()) return;
        if (UIHelper.dial(requireActivity(), number)) {
            UIHelper.showCallingDialog(requireContext(), name, number);
        }
    }

    private void showOptionMenu() {
        final String[] selections = {"呼叫", "发短信", "重命名", "编辑", "删除"};
        requireSubActivity().showOptionMenu(selections, (keyCode, event, position, tv) -> {
            if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER
                    || keyCode == KeyEvent.KEYCODE_ENTER
                    || keyCode == KeyEvent.KEYCODE_MENU) {
                requireSubActivity().closeOptionMenu();
                switch (position) {
                    case 0 -> call();
                    case 1 -> requireSubActivity().fragmentStarter(
                            SmsComposeFragment.create(number, true));
                    case 2 -> requireSubActivity().fragmentStarter(
                            ContactEditFragment.createRename(contactId, name, number));
                    case 3 -> requireSubActivity().fragmentStarter(
                            ContactEditFragment.create(contactId, name, number));
                    case 4 -> confirmDelete();
                }
            }
            return true;
        });
    }

    private void confirmDelete() {
        UIHelper.showDoubleConfirmDialog(requireContext(),
                "确认删除？", "确认删除？",
                () -> {
                    int rows = 0;
                    try {
                        rows = requireContext().getContentResolver().delete(
                                ContactsContract.RawContacts.CONTENT_URI,
                                ContactsContract.RawContacts.CONTACT_ID + " = ?",
                                new String[]{String.valueOf(contactId)});
                    } catch (Throwable t) {
                        Log.e(TAG, "delete failed", t);
                    }
                    requireSubActivity().onBackPressed();
                    UIHelper.showCustomDialog(requireContext(),
                            getString(rows > 0 ? R.string.dialog_delete_success : R.string.dialog_delete_fail),
                            null, 1500);
                });
    }
}