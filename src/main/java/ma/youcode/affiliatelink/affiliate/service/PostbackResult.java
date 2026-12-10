package ma.youcode.affiliatelink.affiliate.service;

import ma.youcode.affiliatelink.affiliate.dto.ConversionResponse;

/** What ConversionService.declare returns, so the controller can pick 201 (created) or 200 (duplicate, R-12). */
public record PostbackResult(ConversionResponse conversion, boolean created) {
}
