package com.arkflame.mineclans.hooks;

import static org.junit.Assert.assertEquals;

import java.lang.reflect.Proxy;

import org.junit.Test;

import com.arkflame.mineclans.hooks.FactionPlaceholders.PlaceholderFacts;

/** %mineclans_tasks% is a short alias of %factions_tasks_completed%; both keep resolving to the same value. */
public class TasksPlaceholderAliasTest {

    private static PlaceholderFacts facts() {
        return (PlaceholderFacts) Proxy.newProxyInstance(
                PlaceholderFacts.class.getClassLoader(),
                new Class<?>[] {PlaceholderFacts.class},
                (proxy, method, args) -> "tasksCompleted".equals(method.getName()) ? "7" : null);
    }

    @Test
    public void shortAliasResolvesLikeTheLongName() {
        assertEquals("7", FactionPlaceholders.resolve("tasks_completed", facts()));
        assertEquals("7", FactionPlaceholders.resolve("tasks", facts()));
    }
}
