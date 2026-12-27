package app.crm.customers;

import java.util.UUID;

// reason: email, phone, vat o name, la più forte tra quelle che combaciano
public record SimilarCustomer(UUID id, String objectKey, String title, String city, String reason) {
}
