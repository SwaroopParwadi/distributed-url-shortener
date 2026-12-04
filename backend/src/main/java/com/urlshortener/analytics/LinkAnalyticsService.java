package com.urlshortener.analytics;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class LinkAnalyticsService {

    private final JdbcTemplate jdbc;

    public LinkAnalyticsService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Analytics analytics(long ownerId, long linkId, int days) {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        LocalDate start = today.minusDays(days - 1L);
        LocalDate end = today.plusDays(1);

        List<DailyClicks> rows = jdbc.query("""
                select (event.clicked_at at time zone 'UTC')::date as day,
                       count(event.id) as clicks
                from short_links link
                left join click_events event on event.short_link_id = link.id
                    and event.clicked_at >= ? and event.clicked_at < ?
                where link.id = ? and link.user_id = ?
                group by 1
                """, (result, row) -> new DailyClicks(
                        result.getObject("day", LocalDate.class), result.getLong("clicks")),
                start.atStartOfDay().atOffset(ZoneOffset.UTC),
                end.atStartOfDay().atOffset(ZoneOffset.UTC), linkId, ownerId);

        if (rows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Link not found");
        }

        Map<LocalDate, Long> byDay = rows.stream().filter(row -> row.date() != null)
                .collect(Collectors.toMap(DailyClicks::date, DailyClicks::clicks));
        List<DailyClicks> daily = start.datesUntil(end)
                .map(date -> new DailyClicks(date, byDay.getOrDefault(date, 0L)))
                .toList();
        long total = daily.stream().mapToLong(DailyClicks::clicks).sum();
        return new Analytics(linkId, start, today, total, daily);
    }

    public record Analytics(long linkId, LocalDate from, LocalDate through,
            long totalClicks, List<DailyClicks> daily) {
    }

    public record DailyClicks(LocalDate date, long clicks) {
    }
}
