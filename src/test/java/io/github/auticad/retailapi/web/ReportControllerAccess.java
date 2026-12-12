package io.github.auticad.retailapi.web;

/** Rende visibile ai test un metodo di pacchetto di ReportController. */
public final class ReportControllerAccess {
    private ReportControllerAccess() {
    }

    public static String cell(String text) {
        return ReportController.cell(text);
    }
}
