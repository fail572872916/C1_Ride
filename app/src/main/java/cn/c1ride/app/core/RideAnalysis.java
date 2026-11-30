package cn.c1ride.app.core;

import java.util.*;

/** Analysis retains original samples and explicit gaps, including pauses at the same elapsed time. */
public final class RideAnalysis {
    public final List<RidePoint> points;
    public final long startedMs,elapsedMs;
    public final boolean interrupted;
    public final double cadenceMean,powerMean,heartMean;
    public final int sampleCount;
    private final int[] validCounts=new int[3],maxima={-1,-1,-1};
    public RideAnalysis(List<RidePoint> points) { this(points,true); }
    public RideAnalysis(List<RidePoint> points,boolean retainSamples) {
        if (points.isEmpty()) throw new IllegalArgumentException("Empty ride");
        this.points=retainSamples ? Collections.unmodifiableList(new ArrayList<>(points)) : Collections.emptyList();
        startedMs=points.get(0).timestampMs;
        RidePoint last=points.get(points.size()-1); elapsedMs=last.elapsedMs;
        interrupted=!"stop".equals(last.kind);
        cadenceMean=mean(points,0); powerMean=mean(points,1); heartMean=mean(points,2);
        int count=0;
        for (RidePoint p:points) if (p.isSample()) {
            count++;
            for (int metric=0;metric<3;metric++) if (value(p,metric)>=0) {
                validCounts[metric]++; maxima[metric]=Math.max(maxima[metric],value(p,metric));
            }
        }
        sampleCount=count;
    }
    /** Counts are samples, never an estimate of elapsed-time coverage. */
    public int validCount(int metric) { return validCounts[metric]; }
    public int maximum(int metric) { return maxima[metric]; }
    public static int value(RidePoint p,int metric) {
        return metric==0 ? p.cadence : metric==1 ? p.power : p.heart;
    }
    private static double mean(List<RidePoint> points,int metric) {
        long sum=0,count=0;
        for (RidePoint p:points) if (p.isSample() && value(p,metric)>=0) {
            sum+=value(p,metric); count++;
        }
        return count==0 ? Double.NaN : (double)sum/count;
    }
    /** A line may join only neighboring valid samples; never bridge a missing row or pause. */
    public static boolean joins(RidePoint before,RidePoint after,int metric) {
        return before!=null && before.isSample() && after.isSample()
            && value(before,metric)>=0 && value(after,metric)>=0
            && after.elapsedMs>before.elapsedMs && after.elapsedMs-before.elapsedMs<=5000;
    }
    public static long weekStart(long wall,TimeZone zone) {
        Calendar c=Calendar.getInstance(zone); c.setTimeInMillis(wall);
        c.set(Calendar.HOUR_OF_DAY,0); c.set(Calendar.MINUTE,0); c.set(Calendar.SECOND,0); c.set(Calendar.MILLISECOND,0);
        c.add(Calendar.DATE,-(c.get(Calendar.DAY_OF_WEEK)+5)%7); return c.getTimeInMillis();
    }
    public static final class Week {
        public final long start;
        public long elapsedMs;
        public int count;
        Week(long start) { this.start=start; }
    }
    /** Whole rides are assigned to their local starting week; pauses are already excluded. */
    public static List<Week> weeks(Collection<RideAnalysis> rides,long now,TimeZone zone,int count) {
        List<Week> result=new ArrayList<>();
        Calendar c=Calendar.getInstance(zone); c.setTimeInMillis(weekStart(now,zone)); c.add(Calendar.WEEK_OF_YEAR,1-count);
        for (int i=0;i<count;i++) { result.add(new Week(c.getTimeInMillis())); c.add(Calendar.WEEK_OF_YEAR,1); }
        for (RideAnalysis ride:rides) {
            long start=weekStart(ride.startedMs,zone);
            for (Week week:result) if (week.start==start) { week.count++; week.elapsedMs+=ride.elapsedMs; break; }
        }
        return result;
    }
}
