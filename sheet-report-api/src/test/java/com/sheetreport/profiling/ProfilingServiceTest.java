package com.sheetreport.profiling;

import com.sheetreport.common.DataTable;
import com.sheetreport.profiling.model.ColumnProfile;
import com.sheetreport.profiling.model.DataType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ProfilingServiceTest {

    private ProfilingService profilingService;

    @BeforeEach
    void setUp() {
        profilingService = new ProfilingService();
    }

    @Test
    void testProfileDataTypesAndMeasures() {
        DataTable table = DataTable.builder()
                .headers(List.of("id", "revenue", "expenses", "currency_col", "created_date", "description"))
                .rows(List.of(
                        Map.of("id", "1", "revenue", "100.50", "expenses", "50.25", "currency_col", "$1,500.00", "created_date", "2023-01-01", "description", "item A"),
                        Map.of("id", "2", "revenue", "200.00", "expenses", "75.00", "currency_col", "$2,500.00", "created_date", "2023-01-02", "description", "item B")
                ))
                .build();

        List<ColumnProfile> profiles = profilingService.profile(table);

        assertEquals(6, profiles.size());

        ColumnProfile revenueProfile = profiles.stream().filter(p -> p.getColumnName().equals("revenue")).findFirst().orElseThrow();
        assertEquals(DataType.NUMBER, revenueProfile.getDataType());
        assertTrue(revenueProfile.isMeasure());
        assertEquals("revenue", revenueProfile.getSuggestedBusinessMeaning());

        ColumnProfile expenseProfile = profiles.stream().filter(p -> p.getColumnName().equals("expenses")).findFirst().orElseThrow();
        assertEquals(DataType.NUMBER, expenseProfile.getDataType());
        assertTrue(expenseProfile.isMeasure());
        assertEquals("expenses", expenseProfile.getSuggestedBusinessMeaning());

        ColumnProfile currencyProfile = profiles.stream().filter(p -> p.getColumnName().equals("currency_col")).findFirst().orElseThrow();
        assertEquals(DataType.CURRENCY, currencyProfile.getDataType());
        assertTrue(currencyProfile.isMeasure());

        ColumnProfile dateProfile = profiles.stream().filter(p -> p.getColumnName().equals("created_date")).findFirst().orElseThrow();
        assertEquals(DataType.DATE, dateProfile.getDataType());
        assertFalse(dateProfile.isMeasure());
        assertTrue(dateProfile.isDimension());
        assertEquals("dates", dateProfile.getSuggestedBusinessMeaning());
    }

    @Test
    void testMissingAndDuplicates() {
        DataTable table = DataTable.builder()
                .headers(List.of("category"))
                .rows(List.of(
                        Map.of("category", "Electronics"),
                        Map.of("category", "Electronics"),
                        Map.of() // missing value
                ))
                .build();

        List<ColumnProfile> profiles = profilingService.profile(table);
        ColumnProfile profile = profiles.get(0);

        assertEquals(1, profile.getMissingCount());
        assertEquals(1, profile.getDuplicateCount());
    }
}
