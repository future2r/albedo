/// CSV and TSV files in Albedo.
module name.ulbricht.albedo.lang.csv {
    requires name.ulbricht.albedo.spi;

    provides name.ulbricht.albedo.spi.Language with name.ulbricht.albedo.lang.csv.CsvLanguage,
            name.ulbricht.albedo.lang.csv.TsvLanguage;
}
