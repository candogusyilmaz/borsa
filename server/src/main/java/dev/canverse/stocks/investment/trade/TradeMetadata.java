package dev.canverse.stocks.investment.trade;

import dev.canverse.stocks.common.ListStringSpaceNormalizer;
import dev.canverse.stocks.common.StringSpaceNormalizer;
import jakarta.persistence.Convert;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class TradeMetadata {
    @Convert(converter = ListStringSpaceNormalizer.class)
    private List<String> tags;

    @Convert(converter = StringSpaceNormalizer.class)
    private String notes;
}
