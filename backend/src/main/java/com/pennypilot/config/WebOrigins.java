package com.pennypilot.config;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;

public final class WebOrigins {
    private WebOrigins() {}
    public static List<String> allowed(boolean lesson, String configured) {
        var origins=new ArrayList<String>();
        if(lesson) origins.addAll(List.of("http://localhost:8081","http://127.0.0.1:8081"));
        for(String item:configured.split(",")) {
            String origin=item.strip();
            if(origin.isEmpty()) continue;
            URI uri;
            try {uri=URI.create(origin);} catch(IllegalArgumentException failure) {
                throw new IllegalArgumentException("Configure exact HTTPS frontend origins.",failure);
            }
            if(!"https".equals(uri.getScheme()) || uri.getHost()==null || uri.getUserInfo()!=null ||
                    !uri.getRawPath().isEmpty() || uri.getQuery()!=null || uri.getFragment()!=null || origin.contains("*"))
                throw new IllegalArgumentException("Configure exact HTTPS frontend origins without a trailing slash.");
            origins.add(origin);
        }
        return List.copyOf(origins);
    }
}
