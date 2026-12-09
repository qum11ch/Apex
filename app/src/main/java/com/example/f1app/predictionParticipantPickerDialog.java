package com.example.f1app;

import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.ViewPager2;

import com.bumptech.glide.Glide;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * The answer picker of a prediction. It uses the same layouts as the favorite picker of the
 * profile (dialog_favorite_picker, item_favorite_picker), so both windows look the same.
 */
public final class predictionParticipantPickerDialog extends Dialog {
    public interface OnItemSelected {
        void selected(favoriteItem item);
    }

    private final List<favoriteItem> source = new ArrayList<>();
    private final boolean team;
    private final OnItemSelected listener;
    private final List<favoriteItem> visible = new ArrayList<>();

    private ViewPager2 pager;
    private TextView counter;
    private TextView empty;
    private ParticipantAdapter adapter;
    private ViewPager2.OnPageChangeCallback pageCallback;
    private boolean selectionDelivered;

    public predictionParticipantPickerDialog(Context context, String title, List<favoriteItem> items,
                                             String currentValue, OnItemSelected listener) {
        super(context);
        this.listener = listener;

        favoriteItem current = null;

        for (favoriteItem item : items) {
            if (item == null || item.empty) {
                continue;
            }

            if (Objects.equals(item.value, currentValue)) {
                current = item;
            } else {
                source.add(item);
            }
        }

        if (current != null) {
            source.add(0, current);
        }

        team = !source.isEmpty() && source.get(0).team;
        visible.addAll(source);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        setContentView(R.layout.dialog_favorite_picker);

        TextView heading = findViewById(R.id.pickerTitle);
        EditText search = findViewById(R.id.pickerSearch);
        Button cancel = findViewById(R.id.cancelPicker);

        pager = findViewById(R.id.favoritePager);
        counter = findViewById(R.id.pageIndicator);
        empty = findViewById(R.id.filterMessage);

        findViewById(R.id.toggleFiltersButton).setVisibility(View.GONE);
        findViewById(R.id.driverFiltersScroll).setVisibility(View.GONE);

        heading.setText(team ? R.string.pp_choose_team : R.string.pp_choose_driver);
        search.setHint(team ? R.string.pp_search_team : R.string.pp_search_driver);
        empty.setText(R.string.pp_empty);
        empty.setVisibility(View.GONE);

        adapter = new ParticipantAdapter();
        pager.setAdapter(adapter);

        pageCallback = new ViewPager2.OnPageChangeCallback() {
            @Override
            public void onPageSelected(int position) {
                updateCounter();
            }
        };
        pager.registerOnPageChangeCallback(pageCallback);

        cancel.setOnClickListener(view -> dismiss());

        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence value, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence value, int start, int before, int count) {
                filter(value == null ? "" : value.toString());
            }

            @Override
            public void afterTextChanged(Editable value) {
            }
        });

        pager.setFocusableInTouchMode(true);
        pager.requestFocus();
        updateCounter();

        Window window = getWindow();

        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
                    | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            window.getDecorView().setPadding(0, 0, 0, 0);
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        Window window = getWindow();

        if (window != null) {
            int width = (int) (getContext().getResources().getDisplayMetrics().widthPixels * 0.92f);
            window.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    private void filter(String query) {
        String normalized = normalize(query);
        visible.clear();

        for (favoriteItem item : source) {
            String haystack = normalize(item.driverName + " " + item.familyName
                    + " " + item.teamName + " " + item.value);
            boolean matches = true;

            for (String word : normalized.split("\\s+")) {
                if (!haystack.contains(word)) {
                    matches = false;
                    break;
                }
            }

            if (matches) {
                visible.add(item);
            }
        }

        adapter.notifyDataSetChanged();
        pager.setVisibility(visible.isEmpty() ? View.GONE : View.VISIBLE);
        empty.setVisibility(visible.isEmpty() ? View.VISIBLE : View.GONE);

        if (!visible.isEmpty()) {
            pager.setCurrentItem(0, false);
        }

        updateCounter();
    }

    private static String normalize(String value) {
        return Normalizer.normalize(value == null ? "" : value, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT)
                .replace('ё', 'е')
                .trim();
    }

    private void updateCounter() {
        int total = visible.size();
        int current = total == 0 ? 0 : Math.min(pager.getCurrentItem() + 1, total);
        counter.setText(getContext().getString(R.string.pp_page, current, total));
    }

    private final class ParticipantAdapter extends RecyclerView.Adapter<ParticipantHolder> {
        @NonNull
        @Override
        public ParticipantHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_favorite_picker, parent, false);

            return new ParticipantHolder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull ParticipantHolder holder, int position) {
            favoriteItem item = visible.get(position);
            Context context = holder.itemView.getContext();

            holder.driverName.setVisibility(View.GONE);
            holder.familyName.setVisibility(View.GONE);
            holder.teamName.setVisibility(View.GONE);
            holder.plus.setVisibility(View.GONE);
            holder.image.setVisibility(View.VISIBLE);
            holder.subtitle.setText(R.string.pp_select);

            String label;

            if (item.team) {
                label = item.teamName;

                holder.imageFrame.setBackgroundTintList(ColorStateList.valueOf(Color.TRANSPARENT));
                holder.teamName.setVisibility(View.VISIBLE);
                holder.teamName.setText(item.teamName);
            } else {
                label = item.driverName + " " + item.familyName;

                holder.imageFrame.setBackgroundTintList(ColorStateList.valueOf(
                        ContextCompat.getColor(context, R.color.colorPrimary)
                ));
                holder.driverName.setVisibility(View.VISIBLE);
                holder.familyName.setVisibility(View.VISIBLE);
                holder.driverName.setText(item.driverName);
                holder.familyName.setText(item.familyName);
            }

            holder.itemView.setContentDescription(String.valueOf(label).trim() + ". "
                    + getContext().getString(R.string.pp_select));
            holder.bound = item;

            Glide.with(getContext()).clear(holder.image);
            seasonPhotos.load(
                    holder.image,
                    item.imagePath,
                    item.team ? R.drawable.placeholder_car : R.drawable.placeholder_driver
            );

            holder.itemView.setOnClickListener(view -> {
                if (selectionDelivered || !isShowing()) {
                    return;
                }

                selectionDelivered = true;
                dismiss();
                listener.selected(item);
            });
        }

        @Override
        public int getItemCount() {
            return visible.size();
        }

        @Override
        public void onViewRecycled(@NonNull ParticipantHolder holder) {
            holder.bound = null;
            Glide.with(getContext()).clear(holder.image);
            super.onViewRecycled(holder);
        }
    }

    private static final class ParticipantHolder extends RecyclerView.ViewHolder {
        final FrameLayout imageFrame;
        final ImageView image;
        final TextView plus;
        final TextView driverName;
        final TextView familyName;
        final TextView teamName;
        final TextView subtitle;
        favoriteItem bound;

        ParticipantHolder(View view) {
            super(view);
            imageFrame = view.findViewById(R.id.image_frame);
            image = view.findViewById(R.id.itemImage);
            plus = view.findViewById(R.id.itemPlus);
            driverName = view.findViewById(R.id.itemDriverName);
            familyName = view.findViewById(R.id.itemFamilyName);
            teamName = view.findViewById(R.id.itemTeamName);
            subtitle = view.findViewById(R.id.itemSubtitle);
        }
    }

    @Override
    public void dismiss() {
        if (pager != null && pageCallback != null) {
            pager.unregisterOnPageChangeCallback(pageCallback);
            pageCallback = null;
        }

        if (pager != null) {
            pager.setAdapter(null);
        }

        super.dismiss();
    }
}
