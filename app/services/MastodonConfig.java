package services;

import com.typesafe.config.Config;

import javax.inject.Inject;
import javax.inject.Singleton;

@Singleton
public class MastodonConfig {
    private final String accessToken;
    private final String instance;
    private final int pageSize;
    private final int timeOutMs;

    @Inject
    public MastodonConfig(Config config){
        String rawURI = config.getString("mastodon.instance");
        while(rawURI.endsWith("/")){
            rawURI = rawURI.substring(0,rawURI.length() - 1);
        }
        this.instance = rawURI;
        this.accessToken = config.getString("mastodon.accessToken");
        this.pageSize = Math.max(1, Math.min(40, config.getInt("mastodon.pageSize")));
        this.timeOutMs = config.getInt("mastodon.timeoutMs");
    }

    public String getInstance() {return instance;}
    public String getAccessToken() {return accessToken;}
    public int getPageSize() {return pageSize;}
    public int getTimeoutMs() {return timeOutMs;}

    public boolean isConfigured() {
        return !instance.isEmpty() && !accessToken.isEmpty();
    }

}
