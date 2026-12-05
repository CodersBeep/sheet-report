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
        boolean isMeasure = (dataType == DataType.NUMBER || dataType == DataType.CURRENCY) && !nonNullValues.isEmpty();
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
            if (str.matches("^\\d{4}-\\d{2}-\\d{2}$") || str.matches("^\\d{2}/\\d{2}/\\d{4}$")
                    || (str.matches("(?i)^\\d{1,2}[ -][a-z]{3,9}\\.?[ ,-]+\\d{2,4}$|^[a-z]{3,9}\\.? \\d{1,2},? \\d{4}$")
                        && com.sheetreport.analytics.DateParser.parse(str, false) != null)) {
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
        if (h.contains("price") || h.contains("amount")
                || h.matches(".*\\b(paid (in|out)|debit|credit|deposits?|withdrawals?|balance)\\b.*")) return "currency_amount";
        if (h.contains("date") || h.contains("time") || h.contains("created") || h.contains("updated") || dataType == DataType.DATE) {
            return "dates";
        }
        // Whole words only: "Paid out" is not an ID.
        if (h.matches(".*\\b(id|code|key)\\b.*") || h.endsWith("_id") || header.matches(".*[a-z](ID|Id)$") || h.matches(".*\\bno\\.?$|.*#.*")) {
            return "identifier";
        }
        if (h.contains("name") || h.contains("category") || h.contains("type") || h.contains("status")) {
            return "dimension";
        }
        return dataType == DataType.NUMBER || dataType == DataType.CURRENCY ? "measure" : "general";
    }
}
