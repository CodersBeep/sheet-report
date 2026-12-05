package com.sheetreport.profiling;

import com.sheetreport.common.DataTable;
import com.sheetreport.profiling.model.ColumnProfile;
import com.sheetreport.profiling.model.DataType;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

@Service
public class ProfilingService {

    public List<ColumnProfile> profile(DataTable dataTable) {
        if (dataTable == null || dataTable.getHeaders() == null) {
            return Collections.emptyList();
        }
        List<Map<String, Object>> rows = dataTable.getRows() != null ? dataTable.getRows() : Collections.emptyList();

        return dataTable.getHeaders().stream()
                .map(header -> profileColumn(header, rows))
                .collect(Collectors.toList());
    }

    private ColumnProfile profileColumn(String header, List<Map<String, Object>> rows) {
        List<Object> values = rows.stream()
                .map(row -> row.get(header))
                .toList();

        long missingCount = values.stream().filter(Objects::isNull).count();
        List<Object> nonNullValues = values.stream().filter(Objects::nonNull).toList();
        long duplicateCount = nonNullValues.size() - nonNullValues.stream().distinct().count();

        DataType dataType = detectDataType(nonNullValues);
        boolean isMeasure = (dataType == DataType.NUMBER || dataType == DataType.CURRENCY) && !nonNullValues.isEmpty()
                && !isYearColumn(header, nonNullValues) && !isConstant(nonNullValues);
        boolean isDimension = !isMeasure;

        return ColumnProfile.builder()
                .columnName(header)
                .dataType(dataType)
                .missingCount(missingCount)
                .duplicateCount(duplicateCount)
                .isMeasure(isMeasure)
                .isDimension(isDimension)
                .suggestedBusinessMeaning(proposeMeaning(header, dataType))
                .build();
    }

    /** "Year", "FY" or "Fiscal year" holding whole numbers from 1900 to 2100: a label, not an amount to add up. */
    static boolean isYearColumn(String header, List<Object> values) {
        if (!header.trim().matches("(?i)(fiscal |financial )?(year|yr|fy)")) return false;
        return values.stream().allMatch(v -> v.toString().trim().matches("(19|20)\\d{2}(\\.0+)?"));
    }

    /** The same number on every row (e.g. a year or a flag) says nothing as a measure. */
    private static boolean isConstant(List<Object> values) {
        return values.size() > 1 && values.stream().map(v -> v.toString().trim()).distinct().count() == 1;
    }

    private DataType detectDataType(List<Object> values) {
        if (values.isEmpty()) return DataType.TEXT;

        for (Object value : values) {
            String str = value.toString().trim();
            if (str.isEmpty()) continue;

            // Currency check (e.g. $1,500.00 or $100)
            if (str.matches("^\\$[0-9]{1,3}(,[0-9]{3})*(\\.[0-9]+)?$") || str.matches("^\\$[0-9]+(\\.[0-9]+)?$")) {
                return DataType.CURRENCY;
            }
            // Number check (e.g. 100, 100.50, -25.4)
            if (str.matches("^-?\\d+(\\.\\d+)?$")) {
                return DataType.NUMBER;
            }
            // Date check (e.g. 2023-01-01, 01/01/2023)
            if (str.matches("^\\d{4}-\\d{2}-\\d{2}$") || str.matches("^\\d{2}/\\d{2}/\\d{4}$")) {
                return DataType.DATE;
            }
        }
        return DataType.TEXT;
    }

    private String proposeMeaning(String header, DataType dataType) {
        String h = header.toLowerCase();
        // Costs first: "cost of sales" is an expense, not revenue. A bare "amount"/"price" is ambiguous, so it is
        // only flagged as a money column and the user decides what it means.
        if (h.contains("expense") || h.contains("cost")) return "expenses";
        if (h.contains("revenue") || h.contains("sales")) return "revenue";
        if (h.contains("price") || h.contains("amount")) return "currency_amount";
        if (h.contains("date") || h.contains("time") || h.contains("created") || h.contains("updated") || dataType == DataType.DATE) {
            return "dates";
        }
        if (h.contains("id") || h.contains("code") || h.contains("key")) {
            return "identifier";
        }
        if (h.matches(".*\\b(country|countries|region|city|state|province|territory|location|branch)\\b.*")) return "location";
        if (h.contains("name") || h.contains("category") || h.contains("type") || h.contains("status")) {
            return "dimension";
        }
        return dataType == DataType.NUMBER || dataType == DataType.CURRENCY ? "measure" : "general";
    }
}
