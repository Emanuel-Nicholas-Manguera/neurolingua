package app.neurolingua.mobile;

import android.content.res.AssetManager;
import org.json.JSONArray;
import org.json.JSONException;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.zip.GZIPInputStream;

/** Read only polygons whose bounding box contains the fix. Geometry never leaves the phone. */
final class OrientationMap {
    private final AssetManager assets;
    OrientationMap(AssetManager assets) { this.assets=assets; }

    PhilippineOrientation.Place lookup(double latitude,double longitude,float accuracy,boolean precise) throws IOException, JSONException {
        if(!Float.isFinite(accuracy) || accuracy<=0) return PhilippineOrientation.Place.UNKNOWN;
        String[] found={"","","",""}; // region, locality, legislative district, known venue
        scan("administration",latitude,longitude,accuracy+100,found);
        if(precise && accuracy<=200) scan("districts",latitude,longitude,accuracy+45,found);
        if(precise && accuracy<=50) scan("landmarks",latitude,longitude,accuracy+8,found);
        for(int i=0;i<found.length;i++) if(found[i].equals("?")) found[i]="";
        String country=found[0].isEmpty() && found[1].isEmpty() && found[2].isEmpty() && found[3].isEmpty() ? "" : "Philippines";
        return new PhilippineOrientation.Place(country,found[0],found[1],found[2],found[3]);
    }

    private void scan(String file,double lat,double lon,double margin,String[] found) throws IOException, JSONException {
        try(InputStream input=assets.open("orientation/"+file+".map");
            BufferedReader reader=new BufferedReader(new InputStreamReader(new GZIPInputStream(input),StandardCharsets.UTF_8))) {
            String line;
            double x=lon*100000,y=lat*100000;
            while((line=reader.readLine())!=null) {
                String[] parts=line.split("\t",8);
                if(x<Integer.parseInt(parts[3]) || y<Integer.parseInt(parts[4])
                        || x>Integer.parseInt(parts[5]) || y>Integer.parseInt(parts[6])) continue;
                if(!contains(new JSONArray(parts[7]),x,y,margin)) continue;
                switch(parts[0]) {
                    case "region" -> merge(found,0,parts[1]);
                    case "city" -> {merge(found,0,parts[2]);merge(found,1,parts[1]);}
                    case "district" -> {
                        if(found[1].equals("?") || !found[1].isEmpty() && !sameCity(found[1],parts[2])) continue;
                        int n=Integer.parseInt(parts[1]);
                        merge(found,2,n+PhilippineOrientation.ordinalSuffix(n)+" District of "+parts[2]);
                        localContext(found,parts[2]);
                    }
                    case "venue" -> {
                        if(found[1].equals("?") || !found[1].isEmpty() && !sameCity(found[1],parts[2])) continue;
                        merge(found,3,parts[1]);
                        localContext(found,parts[2]);
                    }
                }
            }
        }
    }
    private static boolean sameCity(String a,String b) {
        return PhilippineOrientation.cityName(a).equals(PhilippineOrientation.cityName(b));
    }
    // These two separately sourced local layers cover only Manila and Parañaque.
    private static void localContext(String[] found,String city) {
        if(found[1].isEmpty()) found[1]=city;
        if(found[0].isEmpty()) found[0]="National Capital Region (NCR)";
    }
    private static void merge(String[] found,int index,String value) {
        if(found[index].isEmpty()) found[index]=value;
        else if(!found[index].equals(value)) found[index]="?";
    }

    private static boolean contains(JSONArray rings,double x,double y,double clearance) throws JSONException {
        boolean inside=false;
        // One unit is 1e-5 degrees. Distances around this fix are in metres.
        double mx=1.1132*Math.cos(Math.toRadians(y/100000.0)),my=1.1057;
        for(int r=0;r<rings.length();r++) {
            JSONArray ring=rings.getJSONArray(r);
            boolean inRing=false;
            for(int i=1;i<ring.length();i++) {
                JSONArray a=ring.getJSONArray(i-1),b=ring.getJSONArray(i);
                double ax=(a.getDouble(0)-x)*mx,ay=(a.getDouble(1)-y)*my;
                double bx=(b.getDouble(0)-x)*mx,by=(b.getDouble(1)-y)*my;
                double dx=bx-ax,dy=by-ay,length=dx*dx+dy*dy;
                double t=length==0 ? 0 : Math.max(0,Math.min(1,-(ax*dx+ay*dy)/length));
                if(Math.hypot(ax+t*dx,ay+t*dy)<=clearance) return false;
                if((ay>0)!=(by>0) && ax-ay*dx/dy>0) inRing=!inRing;
            }
            if(r==0) inside=inRing;
            else if(inRing) return false;
        }
        return inside;
    }
}
