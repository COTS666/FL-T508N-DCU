package com.wtbruh.fakelauncher.ui.view;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.wtbruh.fakelauncher.R;

import java.util.List;

/**
 * 短信详情列表适配器：每条数据格式为 "时间+收发状态\n正文"
 */
public class MessageAdapter extends BaseAdapter {
    private final List<String> data;

    public MessageAdapter(List<String> data) {
        this.data = data;
    }

    @NonNull
    @Override
    public BaseAdapter.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.message_item, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull BaseAdapter.ViewHolder holder, int position) {
        if (holder instanceof ViewHolder) {
            String raw = data.get(position);
            int idx = raw.indexOf('\n');
            ViewHolder vh = (ViewHolder) holder;
            if (idx >= 0) {
                vh.head.setText(raw.substring(0, idx));
                vh.body.setText(raw.substring(idx + 1));
            } else {
                vh.head.setText("");
                vh.body.setText(raw);
            }
        }
        super.onBindViewHolder(holder, position);
    }

    @Override
    public int getItemCount() {
        return data.size();
    }

    public static class ViewHolder extends BaseAdapter.ViewHolder {
        TextView head, body;

        public ViewHolder(@NonNull View itemView) {
            super(itemView);
            head = itemView.findViewById(R.id.itemHead);
            body = itemView.findViewById(R.id.itemBody);
        }
    }
}