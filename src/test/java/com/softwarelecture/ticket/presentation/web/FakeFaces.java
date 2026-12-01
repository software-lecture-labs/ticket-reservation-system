package com.softwarelecture.ticket.presentation.web;

import jakarta.faces.application.FacesMessage;
import jakarta.faces.context.ExternalContext;
import jakarta.faces.context.FacesContext;
import jakarta.faces.context.Flash;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Görünüm sınıflarının ileti ürettiği yolları sunucusuz sınamak için en az davranışlı Faces bağlamı.
 * Yalnız eklenen iletileri ve "iletileri koru" bayrağını kaydeder; diğer her şey boştur.
 */
final class FakeFaces {
    private FakeFaces() {
    }

    /** Geçerli iş parçacığı için sahte bağlamı kurar; sınav bitince {@link Context#close()} çağrılmalıdır. */
    static Context install() {
        return new Context();
    }

    static final class Context extends FacesContext implements AutoCloseable {
        private final List<FacesMessage> messages = new ArrayList<>();
        private final Kept flash = new Kept();
        private final Outside external = new Outside(flash);
        private boolean completed;

        private Context() {
            setCurrentInstance(this);
        }

        /** {@code responseSendError} ile gönderilen son durum kodu; hiç gönderilmediyse 0. */
        int errorStatus() {
            return external.errorStatus;
        }

        List<FacesMessage> messages() {
            return messages;
        }

        boolean messagesKept() {
            return flash.isKeepMessages();
        }

        @Override
        public void addMessage(String clientId, FacesMessage message) {
            messages.add(message);
        }

        @Override
        public ExternalContext getExternalContext() {
            return external;
        }

        @Override
        public void close() {
            setCurrentInstance(null);
        }

        @Override
        public jakarta.faces.application.Application getApplication() {
            return null;
        }

        @Override
        public java.util.Iterator<java.lang.String> getClientIdsWithMessages() {
            return null;
        }

        @Override
        public jakarta.faces.lifecycle.Lifecycle getLifecycle() {
            return null;
        }

        @Override
        public jakarta.faces.application.FacesMessage.Severity getMaximumSeverity() {
            return null;
        }

        @Override
        public java.util.Iterator<jakarta.faces.application.FacesMessage> getMessages() {
            return null;
        }

        @Override
        public java.util.Iterator<jakarta.faces.application.FacesMessage> getMessages(java.lang.String p0) {
            return null;
        }

        @Override
        public jakarta.faces.render.RenderKit getRenderKit() {
            return null;
        }

        @Override
        public boolean getRenderResponse() {
            return false;
        }

        @Override
        public boolean getResponseComplete() {
            return completed;
        }

        @Override
        public jakarta.faces.context.ResponseStream getResponseStream() {
            return null;
        }

        @Override
        public void setResponseStream(jakarta.faces.context.ResponseStream p0) {
            
        }

        @Override
        public jakarta.faces.context.ResponseWriter getResponseWriter() {
            return null;
        }

        @Override
        public void setResponseWriter(jakarta.faces.context.ResponseWriter p0) {
            
        }

        @Override
        public jakarta.faces.component.UIViewRoot getViewRoot() {
            return null;
        }

        @Override
        public void setViewRoot(jakarta.faces.component.UIViewRoot p0) {
            
        }

        @Override
        public void release() {
            
        }

        @Override
        public void renderResponse() {
            
        }

        @Override
        public void responseComplete() {
            completed = true;
        }


    }

    static final class Outside extends ExternalContext {
        private final Flash flash;
        private int errorStatus;

        Outside(Flash flash) {
            this.flash = flash;
        }

        @Override
        public void responseSendError(int statusCode, String message) {
            errorStatus = statusCode;
        }

        @Override
        public Flash getFlash() {
            return flash;
        }

        @Override
        public void dispatch(java.lang.String p0) throws java.io.IOException {
            
        }

        @Override
        public java.lang.String encodeActionURL(java.lang.String p0) {
            return null;
        }

        @Override
        public java.lang.String encodeNamespace(java.lang.String p0) {
            return null;
        }

        @Override
        public java.lang.String encodeResourceURL(java.lang.String p0) {
            return null;
        }

        @Override
        public java.lang.String encodeWebsocketURL(java.lang.String p0) {
            return null;
        }

        @Override
        public java.util.Map<java.lang.String, java.lang.Object> getApplicationMap() {
            return null;
        }

        @Override
        public java.lang.String getAuthType() {
            return null;
        }

        @Override
        public java.lang.Object getContext() {
            return null;
        }

        @Override
        public java.lang.String getInitParameter(java.lang.String p0) {
            return null;
        }

        @Override
        public java.util.Map<java.lang.String, java.lang.String> getInitParameterMap() {
            return null;
        }

        @Override
        public java.lang.String getRemoteUser() {
            return null;
        }

        @Override
        public java.lang.Object getRequest() {
            return null;
        }

        @Override
        public java.lang.String getRequestContextPath() {
            return null;
        }

        @Override
        public java.util.Map<java.lang.String, java.lang.Object> getRequestCookieMap() {
            return null;
        }

        @Override
        public java.util.Map<java.lang.String, java.lang.String> getRequestHeaderMap() {
            return null;
        }

        @Override
        public java.util.Map<java.lang.String, java.lang.String[]> getRequestHeaderValuesMap() {
            return null;
        }

        @Override
        public java.util.Locale getRequestLocale() {
            return null;
        }

        @Override
        public java.util.Iterator<java.util.Locale> getRequestLocales() {
            return null;
        }

        @Override
        public java.util.Map<java.lang.String, java.lang.Object> getRequestMap() {
            return null;
        }

        @Override
        public java.util.Map<java.lang.String, java.lang.String> getRequestParameterMap() {
            return null;
        }

        @Override
        public java.util.Iterator<java.lang.String> getRequestParameterNames() {
            return null;
        }

        @Override
        public java.util.Map<java.lang.String, java.lang.String[]> getRequestParameterValuesMap() {
            return null;
        }

        @Override
        public java.lang.String getRequestPathInfo() {
            return null;
        }

        @Override
        public java.lang.String getRequestServletPath() {
            return null;
        }

        @Override
        public java.net.URL getResource(java.lang.String p0) throws java.net.MalformedURLException {
            return null;
        }

        @Override
        public java.io.InputStream getResourceAsStream(java.lang.String p0) {
            return null;
        }

        @Override
        public java.util.Set<java.lang.String> getResourcePaths(java.lang.String p0) {
            return null;
        }

        @Override
        public java.lang.Object getResponse() {
            return null;
        }

        @Override
        public java.lang.Object getSession(boolean p0) {
            return null;
        }

        @Override
        public java.util.Map<java.lang.String, java.lang.Object> getSessionMap() {
            return null;
        }

        @Override
        public java.security.Principal getUserPrincipal() {
            return null;
        }

        @Override
        public boolean isUserInRole(java.lang.String p0) {
            return false;
        }

        @Override
        public void log(java.lang.String p0) {
            
        }

        @Override
        public void log(java.lang.String p0, java.lang.Throwable p1) {
            
        }

        @Override
        public void redirect(java.lang.String p0) throws java.io.IOException {
            
        }

        @Override
        public void release() {
            
        }


    }

    static final class Kept extends Flash {
        private final Map<String, Object> values = new HashMap<>();
        private boolean keepMessages;

        @Override
        public boolean isKeepMessages() {
            return keepMessages;
        }

        @Override
        public void setKeepMessages(boolean keepMessages) {
            this.keepMessages = keepMessages;
        }

        @Override
        public boolean isRedirect() {
            return false;
        }

        @Override
        public void setRedirect(boolean redirect) {
            // Yönlendirme bu sınamalarda izlenmez.
        }

        @Override
        public void putNow(String key, Object value) {
            values.put(key, value);
        }

        @Override
        public void keep(String key) {
            // Anahtarlar bu sınamalarda saklanmaz.
        }

        @Override
        public void doPrePhaseActions(FacesContext context) {
            // Aşama işlemleri bu sınamalarda yoktur.
        }

        @Override
        public void doPostPhaseActions(FacesContext context) {
            // Aşama işlemleri bu sınamalarda yoktur.
        }

        @Override
        public int size() {
            return values.size();
        }

        @Override
        public boolean isEmpty() {
            return values.isEmpty();
        }

        @Override
        public boolean containsKey(Object key) {
            return values.containsKey(key);
        }

        @Override
        public boolean containsValue(Object value) {
            return values.containsValue(value);
        }

        @Override
        public Object get(Object key) {
            return values.get(key);
        }

        @Override
        public Object put(String key, Object value) {
            return values.put(key, value);
        }

        @Override
        public Object remove(Object key) {
            return values.remove(key);
        }

        @Override
        public void putAll(Map<? extends String, ?> map) {
            values.putAll(map);
        }

        @Override
        public void clear() {
            values.clear();
        }

        @Override
        public Set<String> keySet() {
            return values.keySet();
        }

        @Override
        public Collection<Object> values() {
            return values.values();
        }

        @Override
        public Set<Map.Entry<String, Object>> entrySet() {
            return values.entrySet();
        }
    }
}
