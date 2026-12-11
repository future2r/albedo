package name.ulbricht.albedo.lang.json;

import java.util.List;

import name.ulbricht.albedo.spi.Diagnostic;
import name.ulbricht.albedo.spi.Validator;

/// Reports malformed strings, numbers and words, comments where they are not allowed, the first error of the
/// structure and names that an object has twice.
///
/// @param comments whether comments are allowed
record JsonValidator(boolean comments) implements Validator {

    @Override
    public List<Diagnostic> validate(final String text) {
        return Parser.check(text, this.comments).stream().map(Problem::diagnostic).toList();
    }
}
