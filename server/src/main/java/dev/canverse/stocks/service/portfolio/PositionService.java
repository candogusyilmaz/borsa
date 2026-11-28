package dev.canverse.stocks.service.portfolio;

import dev.canverse.stocks.repository.PositionMapper;
import dev.canverse.stocks.service.portfolio.model.FetchPositionsQuery;
import dev.canverse.stocks.service.portfolio.model.PositionInfo;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class PositionService {
    private final PositionMapper positionMapper;

    public List<PositionInfo> fetchPositions(Long userId, FetchPositionsQuery query) {
        return positionMapper.fetchPositions(userId, query);
    }
}
