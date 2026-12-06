package dev.canverse.stocks.investment.action;

import com.fasterxml.jackson.annotation.JsonInclude;
import dev.canverse.stocks.account.auth.AuthenticationProvider;
import dev.canverse.stocks.common.BadRequestException;
import dev.canverse.stocks.investment.action.CorporateActionService.AdjustmentPreview;
import dev.canverse.stocks.investment.action.CorporateActionService.PreviewStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/positions/{positionId}/split-adjustments/{actionId}")
public class PositionSplitAdjustmentController {
    private final CorporateActionService actions;

    @GetMapping("/preview")
    public SplitAdjustmentPreviewResponse previewSplitAdjustment(@PathVariable String positionId, @PathVariable String actionId) {
        var preview = actions.previewAdjustment(AuthenticationProvider.getUser().getId(), parseId(positionId), parseId(actionId));
        return SplitAdjustmentPreviewResponse.from(preview);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void confirmSplitAdjustment(@PathVariable String positionId, @PathVariable String actionId,
        @Valid @RequestBody ConfirmSplitAdjustmentRequest request) {
        actions.applyAdjustment(AuthenticationProvider.getUser().getId(), parseId(positionId), parseId(actionId),
            request.confirmationRef());
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeSplitAdjustment(@PathVariable String positionId, @PathVariable String actionId) {
        actions.removeAdjustment(AuthenticationProvider.getUser().getId(), parseId(positionId), parseId(actionId));
    }

    private static long parseId(String value) {
        long id = Long.parseLong(value);
        if (id <= 0) {
            throw new BadRequestException("Position and action IDs must be positive.");
        }
        return id;
    }

    public record ConfirmSplitAdjustmentRequest(@NotBlank @Size(max = 500) String confirmationRef) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record SplitAdjustmentPreviewResponse(@NotNull AssetAction.Kind kind, @NotNull LocalDate tradingDate, Instant effectiveAt,
        String oldUnits, String newUnits, @NotNull PreviewStatus status, String detail, String quantityBefore, String quantityAfter,
        String costBasisBefore, String costBasisAfter) {

        private static SplitAdjustmentPreviewResponse from(AdjustmentPreview preview) {
            var action = preview.action();
            return new SplitAdjustmentPreviewResponse(action.kind(), action.tradingDate(), action.effectiveAt(),
                action.oldUnits() == null ? null : Long.toString(action.oldUnits()),
                action.newUnits() == null ? null : Long.toString(action.newUnits()), preview.status(), preview.detail(),
                plain(preview.quantityBefore()), plain(preview.quantityAfter()), plain(preview.costBasisBefore()),
                plain(preview.costBasisAfter()));
        }

        private static String plain(BigDecimal amount) {
            return amount == null ? null : amount.toPlainString();
        }
    }
}
