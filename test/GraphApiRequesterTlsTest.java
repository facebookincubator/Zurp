/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package burp.fetcher;

import static org.junit.jupiter.api.Assertions.assertEquals;

import burp.api.montoya.http.Http;
import burp.api.montoya.http.RequestOptions;
import burp.api.montoya.http.message.requests.HttpRequest;
import burp.api.montoya.internal.MontoyaObjectFactory;
import burp.api.montoya.internal.ObjectFactoryLocator;
import burp.api.montoya.persistence.Preferences;
import burp.zurp.Zurp;
import burp.zurp.ZurpPrefEnum;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Every API call carries the access token, so none may go to a server that was not verified. */
public class GraphApiRequesterTlsTest {

  private final List<Boolean> sentVerified = new ArrayList<>();

  @AfterEach
  public void tearDown() {
    ObjectFactoryLocator.FACTORY = null;
    Zurp.preferences = null;
    Zurp.http = null;
  }

  @Test
  public void testCertificateIsVerifiedByDefault() {
    send(null);
    assertEquals(List.of(true), sentVerified);
  }

  @Test
  public void testInsecureTlsTurnsVerificationOff() {
    send(true);
    assertEquals(List.of(false), sentVerified);
  }

  private void send(Boolean insecureTls) {
    RequestOptions verified = fake(RequestOptions.class, (proxy, method, args) -> null);
    RequestOptions plain =
        fake(
            RequestOptions.class,
            (proxy, method, args) ->
                method.getName().equals("withUpstreamTLSVerification") ? verified : null);
    // Every with... method returns the request itself
    HttpRequest request = fake(HttpRequest.class, (proxy, method, args) -> proxy);

    ObjectFactoryLocator.FACTORY =
        fake(
            MontoyaObjectFactory.class,
            (proxy, method, args) -> method.getName().equals("requestOptions") ? plain : request);
    Zurp.preferences =
        fake(
            Preferences.class,
            (proxy, method, args) -> {
              if (args[0].equals(ZurpPrefEnum.ACCESS_TOKEN.getValue())) {
                return "token";
              }
              return args[0].equals(ZurpPrefEnum.INSECURE_TLS.getValue()) ? insecureTls : null;
            });
    Zurp.http =
        fake(
            Http.class,
            (proxy, method, args) -> {
              sentVerified.add(args.length > 1 && args[1] == verified);
              return null;
            });

    new GraphApiRequester().makeGetRequest("bug_bounty/fbdl_runs", new LinkedHashMap<>());
  }

  private static <T> T fake(Class<T> type, InvocationHandler handler) {
    return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, handler));
  }
}
