package com.wtbruh.fakelauncher.ui.view;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.wtbruh.fakelauncher.R;

import java.util.List;

/**
 * 两行列表适配器（标题 + 副标题），用于通话记录 / 联系人 / 短信列表。
 * 标题/副标题超出可用宽度时，仅在当前选中行滚动播报；光标移走后停下并回到开头。
 */
public class TwoLineAdapter extends BaseAdapter {

    public static class Item {
        public String title;
        public String sub;

        public Item(String title, String sub) {
            this.title = title == null ? "" : title;
            this.sub = sub == null ? "" : sub;
        }
    }

    private final List<Item> data;

    public TwoLineAdapter(List<Item> data) {
        this.data = data;
    }

    @NonNull
    @Override
    public BaseAdapter.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.two_line_item, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull BaseAdapter.ViewHolder holder, int position) {
        Item item = data.get(position);
        if (holder instanceof ViewHolder) {
            ViewHolder vh = (ViewHolder) holder;
            vh.title.setText(item.title);
            vh.sub.setText(item.sub);
        }
        super.onBindViewHolder(holder, position);
        if (holder instanceof ViewHolder) {
            ViewHolder vh = (ViewHolder) holder;
            boolean selected = holder.itemView.isSelected();
            applyMarquee(vh.title, selected);
            applyMarquee(vh.sub, selected);
        }
    }

    /**
     * 只有选中行的 TextView 才保持 selected 并滚动；未选中行明确取消 selected 并复位到行首，
     * 避免 RecyclerView 复用或父容器 selected 传播导致非选中行也滚动、或光标移走后停在中间。
     */
    private static void applyMarquee(TextView tv, boolean selected) {
        if (tv == null) return;
        tv.setSelected(false);
        tv.scrollTo(0, 0);
        if (selected) {
            tv.setSelected(true);
        }
    }

    @Override
    public int getItemCount() {
        return data.size();
    }

    public static class ViewHolder extends BaseAdapter.ViewHolder {
        TextView title, sub;

        public ViewHolder(@NonNull View itemView) {
            super(itemView);
            title = itemView.findViewById(R.id.itemTitle);
            sub = itemView.findViewById(R.id.itemSub);
        }
    }
}