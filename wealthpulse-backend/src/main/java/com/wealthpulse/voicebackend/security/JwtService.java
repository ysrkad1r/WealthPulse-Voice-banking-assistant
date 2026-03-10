package com.wealthpulse.voicebackend.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;

import java.security.Key;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

@Service
public class JwtService {

    // application.properties icerisinden okunacak
    private static final String SECRET_KEY = "8ace79935d48a8aa1e7a6ff37f55a3b9c9b17444e69c6c5a89446f9ab5511cb2";

    // Token expire date (in ms type)
    private static final long JWT_EXPIRATION = 1000 * 60 * 60 * 24;

    public String generateToken(UserDetails userDetails){
        return generateToken(new HashMap<>(), userDetails);
    }

    public String generateToken(Map<String,Object> extraClaims, UserDetails userDetails){
        return Jwts.builder()
                .setClaims(extraClaims)
                .setSubject(userDetails.getUsername()) // Token kimin ?
                .setIssuedAt(new Date(System.currentTimeMillis())) //Token ne zaman uretildi ?
                .setExpiration(new Date(System.currentTimeMillis() + JWT_EXPIRATION)) //Token ne zaman expire olacak ?
                .signWith(getSignInKey(), SignatureAlgorithm.HS256) //Hangi anahtarla ne tur bir sifreleme yapilacak ?
                .compact();
    }

    public String extractUsername(String token){
        return extractClaim(token, Claims::getSubject); //Token icerisinden username extraction
    }

    // Token validation
    public boolean isTokenValid(String token, UserDetails userDetails){
        final String username = extractUsername(token);
        return (username.equals(userDetails.getUsername())) && !isTokenExpired(token);
    }

    // Token validation check by expiration
    private boolean isTokenExpired(String token) {
        return extractExpiration(token).before(new Date());
    }

    // Get token expire date
    private Date extractExpiration(String token) {
        return extractClaim(token, Claims::getExpiration);
    }

    // Get specific information from Claim (payload)
    private <T> T extractClaim(String token, Function<Claims, T> claimsResolver) {
        final Claims claims = extractAllClaims(token);
        return claimsResolver.apply(claims);
    }

    // Extract all data from token (payload data) and return them
    private Claims extractAllClaims(String token){
        return Jwts.parserBuilder()
                .setSigningKey(getSignInKey())
                .build()
                .parseClaimsJws(token)
                .getBody();
    }

    // Get SignIn key for access claims
    private Key getSignInKey() {
        byte[] keyBytes = Decoders.BASE64.decode(SECRET_KEY);
        return Keys.hmacShaKeyFor(keyBytes);
    }

}
