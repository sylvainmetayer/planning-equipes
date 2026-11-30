package dev.sylvain.planning.api;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * A route that only <b>renders</b> a PDF or an ICS, or an archive of them —
 * nothing is written, nothing is solved — and stays open to a lecteur (ADR 0099:
 * PDF and ICS exports are allowed). On a {@code POST}, rendering the plan the
 * caller sends, it is the one exception to « a lecteur's writes are refused ».
 * On a {@code GET} producing an archive, rendering the persisted plan, it says
 * the archive holds laid-out documents and not raw data (ADR 0135). The
 * structural test lists each one and checks it produces nothing else.
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface ExportForLecteur {}
