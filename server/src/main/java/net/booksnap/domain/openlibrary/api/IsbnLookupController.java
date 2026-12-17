package net.booksnap.domain.openlibrary.api;

import net.booksnap.domain.openlibrary.api.dto.IsbnLookupResponse;
import net.booksnap.domain.openlibrary.service.IsbnLookupService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("api/v1/isbn-lookup")
public class IsbnLookupController {

    private final IsbnLookupService isbnLookupService;

    public IsbnLookupController(IsbnLookupService isbnLookupService) {
        this.isbnLookupService = isbnLookupService;
    }

    @GetMapping("/{isbn}")
    public IsbnLookupResponse lookUp(@PathVariable String isbn) {
        return isbnLookupService.lookUp(isbn);
    }
}
