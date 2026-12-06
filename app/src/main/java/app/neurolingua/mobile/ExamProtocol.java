package app.neurolingua.mobile;

import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.stream.Collectors;
import java.util.List;
import java.util.Locale;

/** The visit contains 30 binary criteria. Several criteria share one uninterrupted response. */
final class ExamProtocol {
    enum Cue {
        YEAR("What year are we in?", "Anong taon na ngayon?"),
        SEASON("What season is it where we are?", "Anong panahon ngayon sa lugar na ito?"),
        DATE("What day of the month is it?", "Ika-ilan ngayon ng buwan?"),
        WEEKDAY("Which day of the week is today?", "Anong araw ng linggo ngayon?"),
        MONTH("Which month are we in?", "Anong buwan na ngayon?"),
        DAYPART("What part of the day is it now?", "Anong bahagi ng araw ngayon?"),
        COUNTRY("What country are we in?", "Saang bansa tayo ngayon?"),
        PHREGION("What region are we in?", "Saang rehiyon tayo ngayon?"),
        PHCITY("What city are we in?", "Saang lungsod tayo ngayon?"),
        DISTRICT("What congressional district are we in?", "Saang distrito ng kongreso tayo ngayon?"),
        VENUE("Where are we right now? What is the name or kind of place?", "Nasaan tayo ngayon? Ano ang pangalan o uri ng lugar na ito?"),
        REGION("Which state or region are we in?", "Nasa anong rehiyon o estado tayo ngayon?"),
        COUNTY("Which county or province are we in?", "Saang lalawigan o county tayo naroon?"),
        CITY("Which town or city are we in?", "Nasa anong lungsod o bayan tayo ngayon?"),
        FACILITY("What is the name of this place?", "Ano ang pangalan ng lugar na ito?"),
        FLOOR("What floor of this building are we on now?", "Nasa anong palapag tayo?"),
        HOUSE("Whose home are we in?", "Kaninong tahanan ito?"),
        ROOM("Which room are we in?", "Ano ang tawag sa kuwartong ito?"),
        REGISTER("Listen to the examiner's three words. When they finish, say the words back.", "Pakinggan ang tatlong salitang sasabihin ng tagasuri. Pagkatapos, ulitin ang mga ito."),
        SUBTRACT("Starting at one hundred, count back by seven. Give five answers.", "Magsimula sa isang daan. Magbawas ng pito bawat beses. Magbigay ng limang sagot."),
        SPELL("Listen to the word the examiner gives you. Spell it backwards.", "Pakinggan ang salitang ibibigay ng tagasuri. Baybayin ito nang pabaliktad."),
        RECALL("Which words do you remember from earlier?", "Ano po ang mga salitang binanggit kanina?"),
        NAME("What do you call the object the examiner is showing you?", "Ano ang tawag ninyo sa bagay na ipinapakita ng tagasuri?"),
        REPEAT("Listen to the examiner's phrase, then say it back exactly as you heard it.", "Pakinggan ang parirala ng tagasuri. Pagkatapos, ulitin ito nang eksakto."),
        WELCOME("Hello, I'm Neo. Your examiner will be here with you. Take your time. Let me know if you need a break.", "Kumusta po, ako si Neo. Kasama ninyo ang tagasuri. Sabihin ninyo kung kailangan ng pahinga."),
        LISTEN("Your examiner will give this part. I'm ready to listen when you are.", "Ang tagasuri ang magbibigay ng bahaging ito. Handa akong makinig kapag handa na kayo."),
        CHECK("I heard you. Please check the words on the screen.", "Nasagap ko po ang inyong sinabi. Pakitingnan kung tama ang nakasulat."),
        PAUSE("Of course. Take your time. We can continue when you are ready.", "Sige po, magpahinga muna tayo. Maaari tayong magpatuloy kapag handa na kayo."),
        HELP("Answer in your own words. You can speak, type, or ask the examiner for a break.", "Sumagot sa sariling salita. Maaaring magsalita, mag-type o humiling ng pahinga."),
        HANDOFF("Thank you. Please give the phone to your examiner for the hands-on tasks.", "Salamat po. Ibigay muna ang telepono sa tagasuri para sa susunod na mga gawain."),
        FINISH("Thank you for your time. Your examiner can now review the visit.", "Salamat po sa inyong oras. Maaari nang suriin ng tagasuri ang mga naitala.");
        final String en, fil;
        Cue(String en, String fil) { this.en = en; this.fil = fil; }
        String text(boolean filipino) { return filipino ? fil : en; }
        String asset(boolean filipino) { return "maria/" + (filipino ? "fil_" : "en_") + name().toLowerCase(Locale.ROOT) + ".mp3"; }
    }
    record Setup(boolean home, boolean filipino, boolean spelling, boolean examinerReads, String season, String region,
                 String county, String city, String site, String level, String[] words,
                 String spellWord, String object1, String object2, String phrase) {
        void validate() {
            for (String field : Arrays.asList(season, region, county, city, site, level, object1, object2, phrase))
                if (field == null || field.trim().isEmpty()) throw new IllegalArgumentException("Complete each visit reference.");
            if (words == null || words.length != 3 || Arrays.stream(words).anyMatch(w -> !normal(w).matches("\\p{L}+( \\p{L}+)*"))
                    || Arrays.stream(words).map(ExamProtocol::normal).collect(Collectors.toSet()).size() != 3)
                throw new IllegalArgumentException("Enter three different words, separated by commas.");
            if (spelling && !normal(spellWord).matches("\\p{L}{5}"))
                throw new IllegalArgumentException("Enter the five-letter attention word from your form.");
        }
    }
    record Point(String key, String label, String reference) { }
    static List<Point> points(Setup s, LocalDate day) {
        s.validate();
        List<Point> rows = new ArrayList<>();
        String[] time = s.home ? new String[]{"date","month","year","weekday","season"} : new String[]{"year","season","date","weekday","month"};
        for (String key : time) {
            String ref = switch (key) {
                case "year" -> String.valueOf(day.getYear());
                case "date" -> String.valueOf(day.getDayOfMonth());
                case "weekday" -> day.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.ENGLISH);
                case "month" -> day.getMonth().getDisplayName(TextStyle.FULL, Locale.ENGLISH);
                default -> s.season.trim();
            };
            rows.add(new Point(key, key.substring(0,1).toUpperCase(Locale.ROOT) + key.substring(1), ref));
        }
        String[] places = s.home ? new String[]{"house","room","city","county","region"} : new String[]{"region","county","city","facility","floor"};
        for (String key : places) {
            String ref = switch(key) {
                case "region" -> s.region; case "county" -> s.county; case "city" -> s.city;
                case "house", "facility" -> s.site; default -> s.level;
            };
            rows.add(new Point(key, key.substring(0,1).toUpperCase(Locale.ROOT)+key.substring(1), ref.trim()));
        }
        appendRemaining(rows,s.spelling,s.words,s.spellWord,s.object1,s.object2,s.phrase);
        return rows;
    }

    static List<Point> philippinePoints(java.time.ZonedDateTime start, boolean spelling) {
        java.time.ZonedDateTime local=start.withZoneSameInstant(PhilippineOrientation.ZONE);
        List<Point> rows=new ArrayList<>(30);
        rows.add(new Point("date","Date",String.valueOf(local.getDayOfMonth())));
        rows.add(new Point("month","Month",local.getMonth().getDisplayName(TextStyle.FULL,Locale.ENGLISH)));
        rows.add(new Point("year","Year",String.valueOf(local.getYear())));
        rows.add(new Point("weekday","Day of the week",local.getDayOfWeek().getDisplayName(TextStyle.FULL,Locale.ENGLISH)));
        rows.add(new Point("daypart","Part of the day",PhilippineOrientation.daypart(local.getHour())));
        rows.add(new Point("country","Country",""));
        rows.add(new Point("phregion","Region",""));
        rows.add(new Point("phcity","City",""));
        rows.add(new Point("district","Congressional district",""));
        rows.add(new Point("venue","Current place",""));
        appendRemaining(rows,spelling,new String[]{"ball","flag","tree"},"WORLD","wristwatch","pencil","No if, ands, or buts");
        String[] actions={"Took the sheet","Folded it in half","Placed it on the floor"};
        for(int i=0;i<actions.length;i++) rows.set(24+i,new Point("observe",actions[i],rows.get(24+i).reference()));
        return rows;
    }

    private static void appendRemaining(List<Point> rows, boolean spelling, String[] words, String spellWord,
                                        String object1, String object2, String phrase) {
        for (int i=0; i<3; i++) rows.add(new Point("register", "Registration · word " + (i+1), words[i].trim()));
        String reversed = spelling ? new StringBuilder(normal(spellWord)).reverse().toString() : "";
        for (int i=0; i<5; i++) rows.add(new Point(spelling ? "spell" : "subtract", "Attention · position " + (i+1),
                spelling ? reversed.substring(i,i+1) : String.valueOf(100 - (i+1)*7)));
        for (int i=0; i<3; i++) rows.add(new Point("recall","Recall · word " + (i+1),words[i].trim()));
        rows.add(new Point("name","Naming · first object",object1.trim()));
        rows.add(new Point("name","Naming · second object",object2.trim()));
        rows.add(new Point("repeat","Phrase repetition",phrase.trim()));
        String[] criteria = {"First action","Second action","Third action","Written instruction followed","Sentence writing","Figure copying"};
        for (String criterion : criteria) rows.add(new Point("observe",criterion,"Examiner observation using the selected form"));
    }
    static String normal(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+"," ").trim().replaceAll("\\s+"," ");
    }
    static int count(int start) { return switch(start) { case 10,18 -> 3; case 13 -> 5; default -> 1; }; }
    static int turn(int position) { return position < 10 ? position+1 : position < 13 ? 11 : position < 18 ? 12 : position < 21 ? 13 : position-7; }
    static String section(int pos) {
        if (pos < 5) return "Orientation to time";
        if (pos < 10) return "Orientation to place";
        if (pos < 13) return "Registration";
        if (pos < 18) return "Attention";
        if (pos < 21) return "Delayed recall";
        if (pos < 23) return "Object naming";
        if (pos == 23) return "Phrase repetition";
        return "Observed tasks";
    }
    static boolean modelType(String key) { return key.equals("year") || key.equals("weekday") || key.equals("month"); }
    static Cue cue(String key) { return Cue.valueOf(key.toUpperCase(Locale.ROOT)); }
    enum Request { PAUSE, HELP, REPEAT }
    static Request control(String words) {
        return switch(normal(words)) {
            case "can we pause", "can i take a break", "i need a break", "pause the test", "pahinga muna", "pwede po bang magpahinga", "sandali lang po", "can we take a break" -> Request.PAUSE;
            case "how do i answer", "what do i do", "paano ako sasagot", "paano po sumagot" -> Request.HELP;
            case "please repeat the question", "can you repeat that", "can you repeat the question", "pakiulit po", "puwede pong pakiulit", "pakiulit ang tanong" -> Request.REPEAT;
            default -> null;
        };
    }
    private ExamProtocol() { }
}
