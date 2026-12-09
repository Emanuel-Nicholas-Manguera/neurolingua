package app.neurolingua.mobile;

import java.text.Normalizer;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class PhilippineOrientation {
    static final ZoneId ZONE = ZoneId.of("Asia/Manila");
    record Place(String country, String region, String city, String district, String venue) {
        static final Place UNKNOWN = new Place("", "", "", "", "");
        String[] references() { return new String[]{country, region, city, district, venue}; }
    }

    static String daypart(int hour) {
        if (hour < 5) return "Midnight";
        if (hour < 12) return "Morning";
        return hour < 18 ? "Afternoon" : "Evening";
    }

    static boolean placeKey(String key) {
        return switch (key) { case "country","phregion","phcity","district","venue" -> true; default -> false; };
    }
    static String plain(String text) {
        return Normalizer.normalize(text == null ? "" : text, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "").toLowerCase(java.util.Locale.ROOT)
                .replaceAll("[^\\p{L}\\p{N}]+", " ").trim().replaceAll("\\s+", " ");
    }

    private static final String[] WEEK_EN = {"monday","tuesday","wednesday","thursday","friday","saturday","sunday"};
    private static final String[] WEEK_FIL = {"lunes","martes","miyerkules","huwebes","biyernes","sabado","linggo"};
    private static final String[] MONTH_EN = {"january","february","march","april","may","june","july","august","september","october","november","december"};
    private static final String[] MONTH_FIL = {"enero","pebrero","marso","abril","mayo","hunyo","hulyo","agosto","setyembre","oktubre","nobyembre","disyembre"};
    private static final String[][] DAYPARTS = {
            {"midnight","hatinggabi","hating gabi","madaling araw","after midnight"},
            {"morning","umaga"}, {"afternoon","hapon","tanghali","noon"}, {"evening","night","gabi"}};
    private static final String[] ORDINALS = {"first","second","third","fourth","fifth","sixth","seventh","eighth"};
    private static final String[] FIL_ORDINALS = {"unang","ikalawang","ikatlong","ikaapat","ikalimang","ikaanim","ikapitong","ikawalong"};
    private static final String[] FIL_NUMBERS = {"isa","dalawa","tatlo","apat","lima","anim","pito","walo"};
    private static final String[] NUMBER_EN = {"","one","two","three","four","five","six","seven","eight","nine","ten","eleven","twelve","thirteen","fourteen","fifteen","sixteen","seventeen","eighteen","nineteen"};
    private static final String[] DATE_EN = {"","first","second","third","fourth","fifth","sixth","seventh","eighth","ninth","tenth","eleventh","twelfth","thirteenth","fourteenth","fifteenth","sixteenth","seventeenth","eighteenth","nineteenth"};
    private static final String[] DATE_FIL = {"","isa","dalawa","tatlo","apat","lima","anim","pito","walo","siyam","sampu","labing isa","labindalawa","labintatlo","labing apat","labinlima","labing anim","labimpito","labing walo","labinsiyam"};
    private static final String[] ROMAN = {"","i","ii","iii","iv","v","vi","vii","viii","ix","x","xi","xii","xiii"};
    private static final Pattern REGION = Pattern.compile("^region ([ivx0-9]+(?: [ab])?) (.+)$");

    private static String response(String value) {
        String words=plain(value).replaceAll("\\bpo\\b"," ").replaceAll("\\s+"," ").trim();
        return words.replaceFirst("^(?:ngayon ay |ngayong |today is |it is |it s |we are in |we are at |we re in |we re at |nasa |sa )","")
                .replaceFirst(" (?:tayo ngayon|tayo|ngayon|today|right now)$","").trim();
    }

    static Integer suggestion(String key, String reference, String answer) {
        if (reference.isEmpty() || !(placeKey(key) || key.equals("daypart") || key.equals("date") || key.equals("weekday") || key.equals("month"))) return null;
        String actual=response(answer), expected=plain(reference);
        if (actual.isEmpty()) return null;
        if (actual.equals(expected)) return 1;
        if (key.equals("date")) {
            String date=actual.replaceFirst("^(?:the |ika ?)","").replaceFirst(" ng buwan$","");
            for(int i=1;i<=31;i++) {
                String cardinal=i<20 ? NUMBER_EN[i] : (i<30 ? "twenty" : "thirty")+(i%10==0 ? "" : " "+NUMBER_EN[i%10]);
                String ordinal=i<20 ? DATE_EN[i] : i==20 ? "twentieth" : i==30 ? "thirtieth" : (i<30 ? "twenty " : "thirty ")+DATE_EN[i%10];
                String filipino=i<20 ? DATE_FIL[i] : (i<30 ? "dalawampu" : "tatlumpu")+(i%10==0 ? "" : " t "+DATE_FIL[i%10]);
                String suffix=i>=11 && i<=13 ? "th" : ordinalSuffix(i%10);
                if(date.equals(String.valueOf(i)) || date.equals(i+suffix) || date.equals(cardinal)
                        || date.equals(ordinal) || date.equals(filipino) || i==1 && date.equals("una"))
                    return Integer.toString(i).equals(expected) ? 1 : 0;
            }
        }
        if (key.equals("weekday") || key.equals("month")) {
            String[] english=key.equals("month") ? MONTH_EN : WEEK_EN;
            String[] filipino=key.equals("month") ? MONTH_FIL : WEEK_FIL;
            if (actual.equals("septiyembre") || actual.equals("setiembre")) actual="setyembre";
            if (actual.equals("miyercules")) actual="miyerkules";
            for (int i=0;i<english.length;i++)
                if (actual.equals(english[i]) || actual.equals(filipino[i])) return english[i].equals(expected) ? 1 : 0;
        }
        if (key.equals("daypart")) {
            for(String[] variants:DAYPARTS)
                if(Arrays.asList(variants).contains(actual)) return variants[0].equals(expected) ? 1 : 0;
        }
        if (key.equals("country") && expected.equals("philippines")
                && actual.matches("(?:the )?philippines|pilipinas|republika ng pilipinas|republic of the philippines|ph")) return 1;
        if (key.equals("phregion")) {
            if (expected.matches(".*\\b(?:national capital region|ncr|metro manila)\\b.*")
                    && actual.matches("n c r|ncr|metro manila|metropolitan manila|kalakhang maynila|national capital region")) return 1;
            Matcher m=REGION.matcher(expected);
            if(m.matches() && (actual.equals("region "+m.group(1)) || actual.equals(m.group(2)))) return 1;
            if(m.matches()) {
                String[] designation=m.group(1).split(" ");
                int number=Arrays.asList(ROMAN).indexOf(designation[0]);
                String suffix=designation.length==2 ? designation[1] : "";
                if(number>0 && actual.replace(" ","").matches("(?:region|rehiyon)"+number+suffix)) return 1;
            }
            String[] parts=reference.split("\\s*\\(",2);
            if(parts.length==2 && (actual.equals(plain(parts[0])) || actual.equals(plain(parts[1])))) return 1;
        }
        if (key.equals("phcity") && cityName(expected).equals(cityName(actual))) return 1;
        if (key.equals("district")) {
            String number=expected.split(" ")[0].replaceAll("\\D","");
            for(int i=0;i<ORDINALS.length;i++) {
                String n=String.valueOf(i+1);
                String token=actual.replaceFirst("^(?:congressional district|district|distrito|ika) ","")
                        .replaceFirst(" (?:congressional district|district|distrito)(?: (?:of|ng) (?:manila|maynila|paranaque))?$","");
                if(token.equals(n) || token.equals(n+ordinalSuffix(i+1)) || token.equals(ORDINALS[i])
                        || token.equals(FIL_ORDINALS[i]) || token.equals(FIL_NUMBERS[i])
                        || token.equals("ika "+FIL_NUMBERS[i]) || token.equals("ika"+FIL_NUMBERS[i])
                        || token.equals(new String[]{"i","ii","iii","iv","v","vi","vii","viii"}[i])) {
                    // A supplied city qualifier must agree with the frozen reference.
                    boolean otherCity=actual.matches(".* (?:of|ng) (manila|maynila|paranaque)$")
                            && !cityName(expected.replaceFirst("^.*? district (?:of )?",""))
                            .equals(cityName(actual.replaceFirst("^.* (?:of|ng) ","")));
                    if(otherCity) return null;
                    return n.equals(number) ? 1 : 0;
                }
            }
        }
        if (key.equals("venue")) {
            if(expected.equals("intramuros") && actual.matches("the walled city|walled city|intramuros manila")) return 1;
            if(expected.equals("sm city manila") && actual.matches("sm manila|s m manila")) return 1;
            boolean smMall=expected.startsWith("sm city ") || expected.startsWith("sm mall ") || expected.equals("sm megamall");
            if(smMall && actual.matches("sm|s m")) return 1;
            if((smMall || expected.matches(".*\\bmall\\b.*")) && actual.matches("mall|a mall|the mall|shopping mall")) return 1;
        }
        return null;
    }

    static String cityName(String name) {
        String normalized=plain(name==null ? "" : name.replaceFirst("\\s*\\(.*$",""))
                .replaceFirst("^city of |^lungsod ng ","").replaceFirst(" city$","");
        return normalized.equals("maynila") ? "manila" : normalized;
    }
    static String ordinalSuffix(int n) { return switch(n) { case 1 -> "st"; case 2 -> "nd"; case 3 -> "rd"; default -> "th"; }; }
    private PhilippineOrientation() {}
}
