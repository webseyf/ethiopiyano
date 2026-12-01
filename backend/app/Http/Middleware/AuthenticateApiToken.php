<?php

namespace App\Http\Middleware;

use App\Models\ApiToken;
use Closure;
use Illuminate\Http\Request;
use Symfony\Component\HttpFoundation\Response;

class AuthenticateApiToken
{
    public function handle(Request $request, Closure $next): Response
    {
        $header = $request->bearerToken();
        if (!$header) {
            return response()->json(['message' => 'Unauthenticated'], 401);
        }

        $hashed = hash('sha256', $header);
        $tokenRecord = ApiToken::where('token', $hashed)->with('user')->first();

        if (!$tokenRecord || !$tokenRecord->user) {
            return response()->json(['message' => 'Invalid token'], 401);
        }

        $tokenRecord->forceFill(['last_used_at' => now()])->saveQuietly();
        $request->setUserResolver(fn () => $tokenRecord->user);
        $request->attributes->set('api_token_id', $tokenRecord->id);

        return $next($request);
    }
}

