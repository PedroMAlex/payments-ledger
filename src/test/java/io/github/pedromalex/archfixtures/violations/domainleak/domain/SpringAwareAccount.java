package io.github.pedromalex.archfixtures.violations.domainleak.domain;

import org.springframework.stereotype.Component;

/** Breaks rule 1: a domain class annotated with a Spring type. */
@Component
public class SpringAwareAccount {
}
