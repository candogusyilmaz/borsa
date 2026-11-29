package dev.canverse.stocks.market.asset;

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class AssetController {
    private final AssetListingRepository assets;

    @GetMapping("/api/assets")
    public List<AssetListing> listAssets() {
        return assets.listActiveAssets();
    }
}
