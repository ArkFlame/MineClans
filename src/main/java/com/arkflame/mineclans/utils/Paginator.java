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
        int startIndex = startIndexOf(pageNumber);
        int endIndex = startIndex + Math.min(itemsPerPage, items.size() - startIndex);
        return new ArrayList<>(items.subList(startIndex, endIndex));
    }

    /**
     * Position in the full list of the first item on {@code pageNumber} (0-based). Pages below 1 start at 0,
     * so callers can number the rows of a page without repeating the arithmetic.
     */
    public int startIndexOf(int pageNumber) {
        return Math.max(0, pageNumber - 1) * itemsPerPage;
    }
}
