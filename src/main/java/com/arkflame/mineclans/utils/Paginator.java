package com.arkflame.mineclans.utils;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

public class Paginator<T> {
    private final List<T> items;
    private final int itemsPerPage;

    public Paginator(Collection<T> items, int itemsPerPage) {
        this.items = new ArrayList<>(items);
        this.itemsPerPage = itemsPerPage;
    }

    public int getTotalPages() {
        return (int) Math.ceil((double) items.size() / itemsPerPage);
    }

    public Collection<T> getPage(int pageNumber) {
        if (pageNumber < 1 || pageNumber > getTotalPages()) {
            return Collections.emptyList();
        }
        int startIndex = (pageNumber - 1) * itemsPerPage;
        int endIndex = startIndex + Math.min(itemsPerPage, items.size() - startIndex);
        return new ArrayList<>(items.subList(startIndex, endIndex));
    }
}
