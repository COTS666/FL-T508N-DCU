package com.wtbruh.fakelauncher.ui.fragment.phone;

import android.os.Bundle;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.wtbruh.fakelauncher.R;
import com.wtbruh.fakelauncher.ui.fragment.BaseFragment;
import com.wtbruh.fakelauncher.ui.view.T9CandidateBar;
import com.wtbruh.fakelauncher.utils.PhoneUiMemory;
import com.wtbruh.fakelauncher.utils.T9Input;
import com.wtbruh.fakelauncher.utils.UIHelper;

/**
 * 新建/编辑联系人（按 HTML 原型）：单页表单，姓名 + 号码两个字段；
 * 输入法面板调起时方向键归输入法（拼音上下翻页、符号页移动高亮、中键确认）；
 * 输入法面板收起时上下键在姓名与号码两个字段间移动；
 * 号码字段上下键可切回姓名字段；姓名用 T9 拼音中文输入；号码只接受数字键（* # 可直接输入）；
 * 姓名/号码使用跑马灯，文字超过可用宽度时才滚动；左软键保存；右软键删除一位/返回；中键在姓名提交候选/切到号码，在号码保存。
 */
public class ContactEditFragment extends BaseFragment {
    private static final String ARG_ID = "contact_id";
    private static final String ARG_NAME = "name";
    private static final String ARG_NUMBER = "number";
    private static final String ARG_RENAME = "rename_only";

    private static final int FOCUS_NAME = 0;
    private static final int FOCUS_PHONE = 1;
    private static final int MAX_PHONE = 20;

    private long contactId = 0;
    private boolean renameOnly = false;
    private String originalNumber = "";
    private final StringBuilder nameBuf = new StringBuilder();
    private final StringBuilder phoneBuf = new StringBuilder();
    private final T9Input t9 = new T9Input();
    private int focus = FOCUS_NAME;

    private TextView nameTv;
    private TextView phoneTv;
    private LinearLayout nameRow;
    private LinearLayout phoneRow;
    private TextView nameBadge;
    private TextView phoneBadge;
    private T9CandidateBar bar;

    public ContactEditFragment() {
    }

    public static ContactEditFragment create(long contactId, String name, String number) {
        return createInternal(contactId, name, number, false);
    }

    /** 仅修改联系人姓名，保留原号码 */
    public static ContactEditFragment createRename(long contactId, String name, String number) {
        return createInternal(contactId, name, number, true);
    }

    private static ContactEditFragment createInternal(long contactId, String name, String number, boolean renameOnly) {
        ContactEditFragment fragment = new ContactEditFragment();
        Bundle args = new Bundle();
        args.putLong(ARG_ID, contactId);
        args.putString(ARG_NAME, name == null ? "" : name);
        args.putString(ARG_NUMBER, number == null ? "" : number);
        args.putBoolean(ARG_RENAME, renameOnly);
        fragment.setArguments(args);
        return fragment;
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (getArguments() != null) {
            contactId = getArguments().getLong(ARG_ID, 0);
            renameOnly = getArguments().getBoolean(ARG_RENAME, false);
            String name = getArguments().getString(ARG_NAME, "");
            String number = getArguments().getString(ARG_NUMBER, "");
            if (name != null) nameBuf.append(name);
            if (number != null) phoneBuf.append(number.replace(" ", ""));
        }
        originalNumber = phoneBuf.toString();
        // 新建默认停在姓名；编辑/重命名也先停在姓名方便修改
        focus = FOCUS_NAME;
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {
        rootView = inflater.inflate(R.layout.fragment_contact_edit, container, false);
        nameTv = rootView.findViewById(R.id.contact_edit_name);
        phoneTv = rootView.findViewById(R.id.contact_edit_phone);
        nameRow = rootView.findViewById(R.id.contact_edit_name_row);
        phoneRow = rootView.findViewById(R.id.contact_edit_phone_row);
        nameBadge = rootView.findViewById(R.id.contact_edit_name_badge);
        phoneBadge = rootView.findViewById(R.id.contact_edit_phone_badge);
        bar = new T9CandidateBar(rootView);
        if (renameOnly && phoneRow != null) phoneRow.setVisibility(View.GONE);
        updateUi();
        return rootView;
    }

    @Override
    public CharSequence getPageTitle() {
        if (renameOnly) return "重命名";
        return contactId > 0 ? "编辑联系人" : "新建联系人";
    }

    private void updateUi() {
        if (rootView == null) return;
        nameTv.setText(nameBuf.toString() + (focus == FOCUS_NAME ? "|" : ""));
        phoneTv.setText(phoneBuf.toString() + (focus == FOCUS_PHONE ? "|" : ""));
        nameRow.setBackgroundColor(focus == FOCUS_NAME ? 0xFF0A2633 : 0xFF000000);
        phoneRow.setBackgroundColor(focus == FOCUS_PHONE ? 0xFF0A2633 : 0xFF000000);
        bar.updateBadge(nameBadge, t9);
        bar.showNumberBadge(phoneBadge);
        if (nameBadge != null) nameBadge.setVisibility(focus == FOCUS_NAME ? TextView.VISIBLE : TextView.GONE);
        if (phoneBadge != null) phoneBadge.setVisibility(focus == FOCUS_PHONE ? TextView.VISIBLE : TextView.GONE);
        // 跑马灯只作用于当前焦点字段；TextView 仅在文字宽度超出时才会真正滚动
        applyMarquee(nameTv, focus == FOCUS_NAME);
        applyMarquee(phoneTv, focus == FOCUS_PHONE && !renameOnly);
        if (focus == FOCUS_NAME) {
            bar.update(t9);
        } else {
            bar.showNumberField(false);
        }
        boolean canDelete = t9.isComposing()
                || (focus == FOCUS_NAME ? nameBuf.length() > 0 : phoneBuf.length() > 0);
        setFooterBar(L_SAVE, canDelete ? R_EDITTEXT : R_DEFAULT);
    }

    /** 跑马灯：只让当前字段保持 selected 并从头开始，未选中字段复位 */
    private static void applyMarquee(TextView tv, boolean active) {
        if (tv == null) return;
        tv.setSelected(false);
        tv.scrollTo(0, 0);
        if (active) tv.setSelected(true);
    }

    /** 输入法面板是否已调起：拼音正在组词（有候选）或处于符号选择页 */
    private boolean isInputMethodOpen() {
        return t9.getMode() == T9Input.MODE_SYMBOL || t9.isComposing();
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_MENU || keyCode == KeyEvent.KEYCODE_SOFT_LEFT) {
            save();
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            if (focus == FOCUS_NAME) {
                if (t9.handleKey(requireContext(), KeyEvent.KEYCODE_BACK, nameBuf)) {
                    updateUi();
                    return true;
                }
                if (nameBuf.length() > 0) {
                    nameBuf.deleteCharAt(nameBuf.length() - 1);
                    t9.onTextDeleted();
                    updateUi();
                    return true;
                }
                return false; // 姓名为空：返回上一页
            } else {
                if (phoneBuf.length() > 0) {
                    phoneBuf.deleteCharAt(phoneBuf.length() - 1);
                    updateUi();
                    return true;
                }
                // 号码为空：先退回到姓名字段，再一次返回才退出
                focus = FOCUS_NAME;
                t9.clearComposition();
                updateUi();
                return true;
            }
        }
        if (focus == FOCUS_NAME) {
            // 输入法面板未调起时，上下键在姓名 / 号码两个字段间移动
            if ((keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_DOWN)
                    && !isInputMethodOpen()) {
                if (!renameOnly) {
                    focus = FOCUS_PHONE;
                    t9.clearComposition();
                    t9.resetLatin();
                    updateUi();
                }
                return true;
            }
            if (t9.handleKey(requireContext(), keyCode, nameBuf)) {
                if (nameBuf.length() > 24) nameBuf.setLength(24);
                updateUi();
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) {
                if (renameOnly) {
                    save();
                } else {
                    focus = FOCUS_PHONE;
                    t9.clearComposition();
                    updateUi();
                }
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                return true;
            }
            return false;
        }
        // 号码字段
        if (keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
            focus = FOCUS_NAME;
            t9.clearComposition();
            t9.resetLatin();
            updateUi();
            return true;
        }
        if (keyCode >= KeyEvent.KEYCODE_0 && keyCode <= KeyEvent.KEYCODE_9) {
            if (phoneBuf.length() < MAX_PHONE) {
                phoneBuf.append((char) ('0' + (keyCode - KeyEvent.KEYCODE_0)));
            }
            updateUi();
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_STAR || keyCode == KeyEvent.KEYCODE_POUND) {
            if (phoneBuf.length() < MAX_PHONE) {
                phoneBuf.append(keyCode == KeyEvent.KEYCODE_STAR ? '*' : '#');
            }
            updateUi();
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) {
            save();
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
            return true;
        }
        return false;
    }

    private void save() {
        if (focus == FOCUS_NAME && t9.isComposing()) {
            t9.commitSelected(requireContext(), nameBuf);
        }
        String nm = nameBuf.toString().trim();
        String num = renameOnly ? originalNumber : phoneBuf.toString().trim();
        if (renameOnly) {
            if (nm.isEmpty()) {
                UIHelper.showCustomDialog(requireContext(), "请输入姓名", null, 1500);
                return;
            }
            boolean ok = contactId > 0
                    && ContactsFragment.updateContact(requireContext(), contactId, nm, num);
            if (ok) {
                ContactsFragment.rememberRenamedContact(contactId, num);
                UIHelper.showCustomDialog(requireContext(), "联系人已重命名", null, 1500);
                requireSubActivity().onBackPressed();
            } else {
                UIHelper.showCustomDialog(requireContext(), "重命名失败，请重试", null, 1500);
            }
            return;
        }
        if (num.isEmpty()) {
            UIHelper.showCustomDialog(requireContext(), "请输入电话号码", null, 1500);
            return;
        }
        if (nm.isEmpty()) nm = "新联系人";
        boolean ok;
        if (contactId > 0) {
            ok = ContactsFragment.updateContact(requireContext(), contactId, nm, num);
        } else {
            long id = ContactsFragment.createContact(requireContext(), nm, num);
            ok = id > 0;
            if (ok) {
                contactId = id;
                PhoneUiMemory.putString(ContactsFragment.KEY_CURSOR_CONTACT, id + "|" + num);
            }
        }
        if (ok) {
            UIHelper.showCustomDialog(requireContext(), "联系人已保存", null, 1500);
            requireSubActivity().onBackPressed();
        } else {
            UIHelper.showCustomDialog(requireContext(), "保存失败，请重试", null, 1500);
        }
    }
}