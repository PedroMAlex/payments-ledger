package io.github.pedromalex.archfixtures.violations.applicationleak.application;

import org.springframework.stereotype.Service;

/** Breaks rule 2: a use case that depends on Spring. */
@Service
public class OpenAccount {
}
