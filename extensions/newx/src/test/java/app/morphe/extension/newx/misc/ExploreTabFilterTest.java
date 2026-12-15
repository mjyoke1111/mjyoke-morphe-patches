package app.morphe.extension.newx.misc;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class ExploreTabFilterTest {
    private static final class FakeUrpTab {
        final String title;
        final String scribe;

        FakeUrpTab(String title, String scribe) {
            this.title = title;
            this.scribe = scribe;
        }
    }

    private static final ExploreTabFilter.ExploreTabInspector<FakeUrpTab> EXPLORE_INSPECTOR =
            new ExploreTabFilter.ExploreTabInspector<FakeUrpTab>() {
                @Override
                public String titleOf(FakeUrpTab tab) {
                    return tab.title;
                }

                @Override
                public String scribeConfigOf(FakeUrpTab tab) {
                    return tab.scribe;
                }
            };

    @Test
    public void filtersSelectedExploreTabsByScribeSectionAndTitle() {
        List<FakeUrpTab> tabs = Arrays.asList(
                new FakeUrpTab("For You", "ScribeConfig(page=explore, section=for_you)"),
                new FakeUrpTab("トレンド", "ScribeConfig(page=explore, section=trending)"),
                new FakeUrpTab("News", "ScribeConfig(page=explore, section=news)"),
                new FakeUrpTab("Sports", "ScribeConfig(page=explore, section=sports)"),
                new FakeUrpTab("Entertainment", "ScribeConfig(page=explore, section=entertainment)")
        );
        Set<String> hidden = new HashSet<>(Arrays.asList("trending", "sports"));

        List<FakeUrpTab> filtered = ExploreTabFilter.filterExploreList(tabs, hidden, EXPLORE_INSPECTOR);
        assertEquals(3, filtered.size());
        assertEquals("For You", filtered.get(0).title);
        assertEquals("News", filtered.get(1).title);
        assertEquals("Entertainment", filtered.get(2).title);
    }

    @Test
    public void keepsAllExploreTabsWhenHidingAllWouldLeaveListEmpty() {
        List<FakeUrpTab> tabs = Arrays.asList(
                new FakeUrpTab("For You", "ScribeConfig(page=explore, section=for_you)"),
                new FakeUrpTab("Trending", "ScribeConfig(page=explore, section=trending)")
        );
        Set<String> hideAll = new HashSet<>(Arrays.asList("for_you", "trending"));

        List<FakeUrpTab> filtered = ExploreTabFilter.filterExploreList(tabs, hideAll, EXPLORE_INSPECTOR);
        assertSame(tabs, filtered);
        assertEquals(2, filtered.size());
    }

    @Test
    public void leavesNonExploreUrpScreensUntouched() {
        List<FakeUrpTab> relationshipTabs = Arrays.asList(
                new FakeUrpTab("Verified Followers", "ScribeConfig(page=followers, section=verified)"),
                new FakeUrpTab("Followers", "ScribeConfig(page=followers, section=all)"),
                new FakeUrpTab("Following", "ScribeConfig(page=following, section=all)")
        );
        Set<String> hidden = new HashSet<>(Arrays.asList("for_you", "trending", "news"));

        List<FakeUrpTab> filtered = ExploreTabFilter.filterExploreList(
                relationshipTabs,
                hidden,
                EXPLORE_INSPECTOR
        );
        assertSame(relationshipTabs, filtered);
    }

    @Test
    public void filtersNotificationTabsAndPreservesAtLeastOneTab() {
        List<String> tabs = Arrays.asList("All", "Verified", "Mentions");
        Set<String> hideVerified = Collections.singleton("Verified");

        List<String> filtered = ExploreTabFilter.filterNotificationList(
                tabs,
                hideVerified,
                tab -> tab
        );
        assertEquals(Arrays.asList("All", "Mentions"), filtered);

        Set<String> hideAll = new HashSet<>(Arrays.asList("All", "Verified", "Mentions", "Priority"));
        List<String> fallback = ExploreTabFilter.filterNotificationList(
                tabs,
                hideAll,
                tab -> tab
        );
        assertSame(tabs, fallback);
        assertEquals(3, fallback.size());
    }
}
