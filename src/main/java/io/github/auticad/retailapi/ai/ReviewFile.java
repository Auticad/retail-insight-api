package io.github.auticad.retailapi.ai;

import io.github.auticad.retailapi.domain.exception.DataImportException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

/**
 * Legge {@code data/reviews.csv}: intestazione {@code id;store_id;date;text}.
 * Il testo è l'ultimo campo, quindi può contenere il punto e virgola senza bisogno di virgolette.
 */
public final class ReviewFile {

    static final String HEADER = "id;store_id;date;text";

    private ReviewFile() {
    }

    public static List<Review> load(Path file) throws DataImportException {
        List<String> lines;
        try {
            lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new DataImportException("impossibile leggere " + file, e);
        }
        if (lines.isEmpty() || !lines.get(0).replace("﻿", "").strip().equals(HEADER)) {
            throw new DataImportException("intestazione errata in " + file + ": attesa " + HEADER, 1, null);
        }
        List<Review> out = new ArrayList<>();
        for (int i = 1; i < lines.size(); i++) {
            if (lines.get(i).isBlank()) {
                continue;
            }
            String[] f = lines.get(i).split(";", 4);
            if (f.length < 4 || f[0].isBlank() || f[3].isBlank()) {
                throw new DataImportException("riga incompleta in " + file, i + 1, null);
            }
            try {
                out.add(new Review(f[0].strip(), f[1].strip(), LocalDate.parse(f[2].strip()), f[3].strip()));
            } catch (DateTimeParseException e) {
                throw new DataImportException("data non valida in " + file, i + 1, e);
            }
        }
        return List.copyOf(out);
    }
}
