package net.booksnap.domain.user.api.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import net.booksnap.domain.book.KeyStage;
import net.booksnap.domain.user.Role;
import net.booksnap.domain.user.Sex;

import static net.booksnap.domain.user.api.dto.AccountFieldRules.EMAIL_DOMAIN_PATTERN;
import static net.booksnap.domain.user.api.dto.AccountFieldRules.EMAIL_MAX_LENGTH;
import static net.booksnap.domain.user.api.dto.AccountFieldRules.EMAIL_TOO_LONG;
import static net.booksnap.domain.user.api.dto.AccountFieldRules.HOUSE_MAX_LENGTH;
import static net.booksnap.domain.user.api.dto.AccountFieldRules.HOUSE_TOO_LONG;
import static net.booksnap.domain.user.api.dto.AccountFieldRules.INVALID_EMAIL;
import static net.booksnap.domain.user.api.dto.AccountFieldRules.NAME_TOO_LONG;
import static net.booksnap.domain.user.api.dto.AccountFieldRules.PARENT_EMAIL_TOO_LONG;
import static net.booksnap.domain.user.api.dto.AccountFieldRules.REQUIRED;
import static net.booksnap.domain.user.api.dto.AccountFieldRules.blankToNull;
import static net.booksnap.domain.user.api.dto.AccountFieldRules.trim;

public record CreateUserRequest(
        @NotNull(message = REQUIRED) Role role,
        @NotBlank(message = REQUIRED) @Size(max = 255, message = NAME_TOO_LONG) String firstName,
        @NotBlank(message = REQUIRED) @Size(max = 255, message = NAME_TOO_LONG) String lastName,
        @NotBlank(message = REQUIRED) @Size(max = EMAIL_MAX_LENGTH, message = EMAIL_TOO_LONG) String email,
        KeyStage keyStage,
        @Size(max = HOUSE_MAX_LENGTH, message = HOUSE_TOO_LONG) String house,
        @Size(max = EMAIL_MAX_LENGTH, message = PARENT_EMAIL_TOO_LONG) String parentEmail,
        Sex sex
) {

    public CreateUserRequest {
        firstName = trim(firstName);
        lastName = trim(lastName);
    }

    // The email, the house and the parent email keep the value received, which their length is
    // judged on; their getters give the trimmed value that is checked for format and stored.
    // Hibernate Validator validates a getX() as the property x, never a record accessor. A blank
    // parent email becomes null: the `email` domain would refuse an empty string.
    @Email(message = INVALID_EMAIL)
    @Pattern(regexp = EMAIL_DOMAIN_PATTERN, message = INVALID_EMAIL)
    public String getEmail() {
        return trim(email);
    }

    public String getHouse() {
        return blankToNull(house);
    }

    @Email(message = INVALID_EMAIL)
    @Pattern(regexp = EMAIL_DOMAIN_PATTERN, message = INVALID_EMAIL)
    public String getParentEmail() {
        return blankToNull(parentEmail);
    }

    @AssertTrue(message = "Key stage is required for a student.")
    boolean isKeyStageGivenForStudent() {
        return role != Role.user || keyStage != null;
    }
}
