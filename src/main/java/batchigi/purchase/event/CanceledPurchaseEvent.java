package batchigi.purchase.event;

public record CanceledPurchaseEvent(
        Long purchaseId,
        Long buyerId,
        Long sellerId,
        Long productId,
        ReleaseReason reason
) {
}
