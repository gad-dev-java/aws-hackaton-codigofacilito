package com.pasoclaro.common.form;

import com.pasoclaro.common.document.*;
import com.pasoclaro.common.form.RecognitionProfile.*;
import java.math.BigInteger;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;

/** Deterministic registration and exact ordered-token comparison, never semantic matching. */
public final class KnownFormRecognizer {
    private static final Pattern TOKEN=Pattern.compile("[\\p{L}]+|[0-9]+");
    public static List<String> tokens(String text){
        if(text==null)return List.of();
        String normalized=Normalizer.normalize(text,Normalizer.Form.NFKD).replaceAll("\\p{M}+","").toLowerCase(Locale.ROOT);
        var match=TOKEN.matcher(normalized);var result=new ArrayList<String>();
        while(match.find()){
            String value=match.group();
            result.add(Character.isDigit(value.charAt(0))?new BigInteger(value).toString():value);
        }
        return List.copyOf(result);
    }
    public static final class Rejected extends RuntimeException {
        private final String code;
        public Rejected(String code){super(code);this.code=code;}
        public String code(){return code;}
    }
    private Rejected unreadable(){return new Rejected("UNREADABLE_DOCUMENT");}
    private record Point(double x,double y){}
    private record Located(OcrDocument.Block word,Point center){}
    private record Region(Field field,List<Located> labels,List<Located> instructions){}
    private record Registration(double a,double b,double c,double d,double e,double f){
        Point apply(double x,double y){return new Point(a*x+b*y+c,d*x+e*y+f);}
    }

    public List<RecognizedSource> recognize(OcrDocument ocr,RecognitionProfile profile){
        if(ocr.pageCount()!=1 || profile.anchors().size()!=3 || profile.fields().size()!=6)throw unreadable();
        var byId=new HashMap<String,OcrDocument.Block>();
        for(var b:ocr.blocks())if(byId.put(b.id(),b)!=null)throw unreadable();
        var lines=ocr.blocks().stream().filter(b->"LINE".equals(b.type())).toList();
        var matched=new ArrayList<OcrDocument.Block>();
        boolean anyIdentity=lines.stream().anyMatch(l->profile.anchors().stream().anyMatch(a->tokens(a.text()).equals(tokens(l.text()))));
        if(!anyIdentity)throw new Rejected("UNRECOGNIZED_FORM");
        var expectedVersion=tokens(profile.anchors().getLast().text());
        for(var line:lines){
            var candidate=tokens(line.text());
            if(candidate.size()>=4 && expectedVersion.size()>=4
                    && candidate.subList(0,4).equals(expectedVersion.subList(0,4)) && !candidate.equals(expectedVersion)){
                if(line.childIds().stream().map(byId::get).anyMatch(w->w==null || low(w,profile)))throw unreadable();
                throw new Rejected("UNRECOGNIZED_FORM");
            }
        }
        for(var anchor:profile.anchors()){
            var candidates=lines.stream().filter(l->tokens(anchor.text()).equals(tokens(l.text()))).toList();
            if(candidates.size()!=1)throw unreadable();
            var line=candidates.getFirst();
            var words=line.childIds().stream().map(byId::get).toList();
            if(words.isEmpty() || words.stream().anyMatch(w->w==null || !"WORD".equals(w.type()) || low(w,profile)))throw unreadable();
            // LINE text alone cannot hide missing or different WORD content.
            if(!tokens(String.join(" ",words.stream().map(OcrDocument.Block::text).toList())).equals(tokens(anchor.text())))throw unreadable();
            matched.add(line);
        }
        var registration=registration(matched,profile.anchors(),profile.lineTolerance());
        var words=ocr.blocks().stream().filter(b->"WORD".equals(b.type())).map(w->new Located(w,registration.apply(cx(w.bounds()),cy(w.bounds())))).toList();
        var regions=new ArrayList<Region>();
        var assigned=new HashSet<String>();
        for(var field:profile.fields()){
            var labels=new ArrayList<Located>();var instructions=new ArrayList<Located>();
            for(var word:words){
                // No text from a response rectangle can supply an instruction.
                if(profile.fields().stream().anyMatch(f->inside(word.center,f.responseBounds(),0)))continue;
                boolean label=inside(word.center,field.labelBounds(),profile.lineTolerance());
                boolean instruction=inside(word.center,field.instructionBounds(),profile.lineTolerance());
                if(label && instruction)throw unreadable();
                if(label || instruction){
                    if(!assigned.add(word.word.id()))throw unreadable();
                    (label?labels:instructions).add(word);
                }
            }
            if(labels.isEmpty() || instructions.isEmpty())throw unreadable();
            regions.add(new Region(field,ordered(labels,profile),ordered(instructions,profile)));
        }
        // Inspect all required words before reporting a legible contradiction anywhere.
        if(regions.stream().flatMap(r->java.util.stream.Stream.concat(r.labels.stream(),r.instructions.stream()))
                .anyMatch(w->low(w.word,profile)))throw unreadable();
        for(var region:regions){
            if(!tokens(text(region.labels)).equals(tokens(region.field.label())))throw new Rejected("UNRECOGNIZED_FORM");
        }
        var result=new ArrayList<RecognizedSource>();
        for(var region:regions){
            String text=text(region.instructions);
            if(!tokens(text).equals(tokens(region.field.instructionText()))){
                // Missing tokens are an incomplete capture; only complete, legible replacement is contradiction.
                if(incomplete(tokens(text),tokens(region.field.instructionText())))throw unreadable();
                throw new Rejected("INCONSISTENT_FORM");
            }
            var selected=region.instructions.stream().map(Located::word).toList();
            double min=selected.stream().mapToDouble(w->w.confidence()).min().orElseThrow();
            double left=selected.stream().flatMap(w->w.polygon().stream()).mapToDouble(RecognizedSource.Point::x).min().orElseThrow();
            double right=selected.stream().flatMap(w->w.polygon().stream()).mapToDouble(RecognizedSource.Point::x).max().orElseThrow();
            double top=selected.stream().flatMap(w->w.polygon().stream()).mapToDouble(RecognizedSource.Point::y).min().orElseThrow();
            double bottom=selected.stream().flatMap(w->w.polygon().stream()).mapToDouble(RecognizedSource.Point::y).max().orElseThrow();
            result.add(new RecognizedSource(region.field.fieldId(),region.field.instructionId(),text,1,
                List.of(new RecognizedSource.Point(left,top),new RecognizedSource.Point(right,top),
                    new RecognizedSource.Point(right,bottom),new RecognizedSource.Point(left,bottom)),min));
        }
        return List.copyOf(result);
    }
    private boolean incomplete(List<String> actual,List<String> expected){
        if(actual.size()>=expected.size())return false;
        int cursor=0;
        for(String token:expected)if(cursor<actual.size() && token.equals(actual.get(cursor)))cursor++;
        return cursor==actual.size();
    }
    private boolean low(OcrDocument.Block w,RecognitionProfile p){
        return w.confidence()==null || !Double.isFinite(w.confidence()) || w.confidence()<p.minWordConfidence()
                || w.page()!=1 || w.polygon().size()<4 || w.text()==null;
    }
    private String text(List<Located> words){return String.join(" ",words.stream().map(w->w.word.text()).toList());}
    private List<Located> ordered(List<Located> words,RecognitionProfile p){
        var remaining=new ArrayList<>(words);remaining.sort(Comparator.comparingDouble(w->w.center.y));
        var result=new ArrayList<Located>();
        while(!remaining.isEmpty()){
            double baseline=remaining.getFirst().center.y;
            var row=remaining.stream().filter(w->w.center.y-baseline<=p.lineTolerance()/2).sorted(Comparator.comparingDouble(w->w.center.x)).toList();
            result.addAll(row);remaining.removeAll(row);
        }
        return result;
    }
    private boolean inside(Point p,Box box,double tolerance){
        return p.x>=box.left()-tolerance && p.x<=box.left()+box.width()+tolerance
            && p.y>=box.top()-tolerance && p.y<=box.top()+box.height()+tolerance;
    }
    private static double cx(Box b){return b.left()+b.width()/2;}
    private static double cy(Box b){return b.top()+b.height()/2;}
    private Registration registration(List<OcrDocument.Block> observed,List<Anchor> canonical,double tolerance){
        double x1=cx(observed.get(0).bounds()),y1=cy(observed.get(0).bounds());
        double x2=cx(observed.get(1).bounds()),y2=cy(observed.get(1).bounds());
        double x3=cx(observed.get(2).bounds()),y3=cy(observed.get(2).bounds());
        double det=x1*(y2-y3)+x2*(y3-y1)+x3*(y1-y2);
        if(!Double.isFinite(det) || Math.abs(det)<1e-6)throw unreadable();
        double[] x=solve(x1,y1,x2,y2,x3,y3,cx(canonical.get(0).bounds()),cx(canonical.get(1).bounds()),cx(canonical.get(2).bounds()),det);
        double[] y=solve(x1,y1,x2,y2,x3,y3,cy(canonical.get(0).bounds()),cy(canonical.get(1).bounds()),cy(canonical.get(2).bounds()),det);
        var map=new Registration(x[0],x[1],x[2],y[0],y[1],y[2]);
        // Anchor extents must register as well as their centers; reject an arbitrary affine fit.
        for(int i=0;i<3;i++){
            var o=observed.get(i);var box=canonical.get(i).bounds();
            var corners=o.polygon().stream().map(p->map.apply(p.x(),p.y())).toList();
            if(corners.size()<4)throw unreadable();
            double width=corners.stream().mapToDouble(Point::x).max().orElseThrow()-corners.stream().mapToDouble(Point::x).min().orElseThrow();
            double height=corners.stream().mapToDouble(Point::y).max().orElseThrow()-corners.stream().mapToDouble(Point::y).min().orElseThrow();
            // One canonical line is the tolerance for physical registration.
            if(Math.abs(width-box.width())>tolerance || Math.abs(height-box.height())>tolerance)throw unreadable();
        }
        return map;
    }
    private double[] solve(double x1,double y1,double x2,double y2,double x3,double y3,double z1,double z2,double z3,double det){
        return new double[]{(z1*(y2-y3)+z2*(y3-y1)+z3*(y1-y2))/det,
            (z1*(x3-x2)+z2*(x1-x3)+z3*(x2-x1))/det,
            (z1*(x2*y3-x3*y2)+z2*(x3*y1-x1*y3)+z3*(x1*y2-x2*y1))/det};
    }
}
