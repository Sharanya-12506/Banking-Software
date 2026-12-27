package com.example.demo.util;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Countries a customer can pick as country of origin, by full name, with the ISO 4217 currency
 * their accounts are held in. Names are stored as shown here (no ISO country codes).
 */
public final class CountryCatalog {

    private static final Map<String, String> CURRENCY_BY_COUNTRY = new LinkedHashMap<>();
    private static final Map<String, String> CANONICAL = new LinkedHashMap<>();

    static {
        add("Afghanistan", "AFN"); add("Albania", "ALL"); add("Algeria", "DZD"); add("Andorra", "EUR");
        add("Angola", "AOA"); add("Antigua and Barbuda", "XCD"); add("Argentina", "ARS"); add("Armenia", "AMD");
        add("Australia", "AUD"); add("Austria", "EUR"); add("Azerbaijan", "AZN"); add("Bahamas", "BSD");
        add("Bahrain", "BHD"); add("Bangladesh", "BDT"); add("Barbados", "BBD"); add("Belarus", "BYN");
        add("Belgium", "EUR"); add("Belize", "BZD"); add("Benin", "XOF"); add("Bhutan", "BTN");
        add("Bolivia", "BOB"); add("Bosnia and Herzegovina", "BAM"); add("Botswana", "BWP"); add("Brazil", "BRL");
        add("Brunei", "BND"); add("Bulgaria", "EUR"); add("Burkina Faso", "XOF"); add("Burundi", "BIF");
        add("Cabo Verde", "CVE"); add("Cambodia", "KHR"); add("Cameroon", "XAF"); add("Canada", "CAD");
        add("Central African Republic", "XAF"); add("Chad", "XAF"); add("Chile", "CLP"); add("China", "CNY");
        add("Colombia", "COP"); add("Comoros", "KMF"); add("Congo", "XAF"); add("Congo (Democratic Republic)", "CDF");
        add("Costa Rica", "CRC"); add("Cote d'Ivoire", "XOF"); add("Croatia", "EUR"); add("Cuba", "CUP");
        add("Cyprus", "EUR"); add("Czechia", "CZK"); add("Denmark", "DKK"); add("Djibouti", "DJF");
        add("Dominica", "XCD"); add("Dominican Republic", "DOP"); add("Ecuador", "USD"); add("Egypt", "EGP");
        add("El Salvador", "USD"); add("Equatorial Guinea", "XAF"); add("Eritrea", "ERN"); add("Estonia", "EUR");
        add("Eswatini", "SZL"); add("Ethiopia", "ETB"); add("Fiji", "FJD"); add("Finland", "EUR");
        add("France", "EUR"); add("Gabon", "XAF"); add("Gambia", "GMD"); add("Georgia", "GEL");
        add("Germany", "EUR"); add("Ghana", "GHS"); add("Greece", "EUR"); add("Grenada", "XCD");
        add("Guatemala", "GTQ"); add("Guinea", "GNF"); add("Guinea-Bissau", "XOF"); add("Guyana", "GYD");
        add("Haiti", "HTG"); add("Honduras", "HNL"); add("Hong Kong", "HKD"); add("Hungary", "HUF");
        add("Iceland", "ISK"); add("India", "INR"); add("Indonesia", "IDR"); add("Iran", "IRR");
        add("Iraq", "IQD"); add("Ireland", "EUR"); add("Israel", "ILS"); add("Italy", "EUR");
        add("Jamaica", "JMD"); add("Japan", "JPY"); add("Jordan", "JOD"); add("Kazakhstan", "KZT");
        add("Kenya", "KES"); add("Kiribati", "AUD"); add("Kosovo", "EUR"); add("Kuwait", "KWD");
        add("Kyrgyzstan", "KGS"); add("Laos", "LAK"); add("Latvia", "EUR"); add("Lebanon", "LBP");
        add("Lesotho", "LSL"); add("Liberia", "LRD"); add("Libya", "LYD"); add("Liechtenstein", "CHF");
        add("Lithuania", "EUR"); add("Luxembourg", "EUR"); add("Macau", "MOP"); add("Madagascar", "MGA");
        add("Malawi", "MWK"); add("Malaysia", "MYR"); add("Maldives", "MVR"); add("Mali", "XOF");
        add("Malta", "EUR"); add("Marshall Islands", "USD"); add("Mauritania", "MRU"); add("Mauritius", "MUR");
        add("Mexico", "MXN"); add("Micronesia", "USD"); add("Moldova", "MDL"); add("Monaco", "EUR");
        add("Mongolia", "MNT"); add("Montenegro", "EUR"); add("Morocco", "MAD"); add("Mozambique", "MZN");
        add("Myanmar", "MMK"); add("Namibia", "NAD"); add("Nauru", "AUD"); add("Nepal", "NPR");
        add("Netherlands", "EUR"); add("New Zealand", "NZD"); add("Nicaragua", "NIO"); add("Niger", "XOF");
        add("Nigeria", "NGN"); add("North Korea", "KPW"); add("North Macedonia", "MKD"); add("Norway", "NOK");
        add("Oman", "OMR"); add("Pakistan", "PKR"); add("Palau", "USD"); add("Palestine", "ILS");
        add("Panama", "PAB"); add("Papua New Guinea", "PGK"); add("Paraguay", "PYG"); add("Peru", "PEN");
        add("Philippines", "PHP"); add("Poland", "PLN"); add("Portugal", "EUR"); add("Qatar", "QAR");
        add("Romania", "RON"); add("Russia", "RUB"); add("Rwanda", "RWF"); add("Saint Kitts and Nevis", "XCD");
        add("Saint Lucia", "XCD"); add("Saint Vincent and the Grenadines", "XCD"); add("Samoa", "WST");
        add("San Marino", "EUR"); add("Sao Tome and Principe", "STN"); add("Saudi Arabia", "SAR");
        add("Senegal", "XOF"); add("Serbia", "RSD"); add("Seychelles", "SCR"); add("Sierra Leone", "SLE");
        add("Singapore", "SGD"); add("Slovakia", "EUR"); add("Slovenia", "EUR"); add("Solomon Islands", "SBD");
        add("Somalia", "SOS"); add("South Africa", "ZAR"); add("South Korea", "KRW"); add("South Sudan", "SSP");
        add("Spain", "EUR"); add("Sri Lanka", "LKR"); add("Sudan", "SDG"); add("Suriname", "SRD");
        add("Sweden", "SEK"); add("Switzerland", "CHF"); add("Syria", "SYP"); add("Taiwan", "TWD");
        add("Tajikistan", "TJS"); add("Tanzania", "TZS"); add("Thailand", "THB"); add("Timor-Leste", "USD");
        add("Togo", "XOF"); add("Tonga", "TOP"); add("Trinidad and Tobago", "TTD"); add("Tunisia", "TND");
        add("Turkey", "TRY"); add("Turkmenistan", "TMT"); add("Tuvalu", "AUD"); add("Uganda", "UGX");
        add("Ukraine", "UAH"); add("United Arab Emirates", "AED"); add("United Kingdom", "GBP");
        add("United States", "USD"); add("Uruguay", "UYU"); add("Uzbekistan", "UZS"); add("Vanuatu", "VUV");
        add("Vatican City", "EUR"); add("Venezuela", "VES"); add("Vietnam", "VND"); add("Yemen", "YER");
        add("Zambia", "ZMW"); add("Zimbabwe", "ZWG");
    }

    private CountryCatalog() {
    }

    private static void add(String name, String currency) {
        CURRENCY_BY_COUNTRY.put(name, currency);
        CANONICAL.put(name.toLowerCase(Locale.ROOT), name);
    }

    /** Country name -> ISO 4217 currency, in display order. */
    public static Map<String, String> all() {
        return Collections.unmodifiableMap(CURRENCY_BY_COUNTRY);
    }

    /** The country's name as listed, matched ignoring case and surrounding spaces. */
    public static Optional<String> canonicalName(String raw) {
        return raw == null ? Optional.empty() : Optional.ofNullable(CANONICAL.get(raw.trim().toLowerCase(Locale.ROOT)));
    }

    public static Optional<String> currencyOf(String country) {
        return canonicalName(country).map(CURRENCY_BY_COUNTRY::get);
    }

    /** Canonical name for a value being saved; blank stays null, anything not in the list is rejected. */
    public static String requireKnown(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return canonicalName(raw).orElseThrow(() ->
                new IllegalArgumentException("Unknown country: " + raw.trim() + ". Choose one from the list."));
    }
}
